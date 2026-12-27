#!/usr/bin/env python3
"""Verifikasi silang APK My Muses (v4.0.3).

Gagal (exit 1) bila ada referensi yang hilang:
- dex tidak berurutan / ada celah (sisa dex lama), manifest,
  resources.arsc, atau assets/bridge.js tidak ada;
- package/versionCode/versionName APK != AppVersion.java (satu sumber versi);
- komponen manifest (activity/service/provider/receiver) yang
  class-nya tidak terdefinisi di dex mana pun;
- initializer androidx.startup yang aktif tapi class-nya hilang,
  atau EmojiCompat/ProfileInstaller initializer yang aktif lagi
  (sengaja dihapus di v4.0.3);
- tipe id.jek.museng.* / androidx.* / com.google.android.material.*
  / rikka.* yang direferensikan dex tapi tidak terdefinisi di dex
  (class hilang = NoClassDefFoundError saat runtime);
- resource R.<tipe>.<nama> yang dipakai source tapi tidak ada di
  resources APK;
- class top-level dari source app tidak terdefinisi di dex.

Jalankan: python3 tests/verify-apk.py <path.apk>
Dipanggil otomatis di akhir build-manual.sh.
"""
import glob
import os
import re
import shutil
import struct
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tests"))
from manifest_policy import (check_manifest,
                             check_version_monotonic,
                             parse_xmltree)
def _find_aapt2():
    env = os.environ.get("AAPT2")
    if env:
        return env
    default = os.path.expanduser(
        "~/android-sdk/build-tools/35.0.0/aapt2")
    if os.path.isfile(default):
        return default
    android_home = os.environ.get("ANDROID_HOME")
    if android_home:
        candidates = sorted(glob.glob(os.path.join(
            android_home, "build-tools", "*", "aapt2")))
        if candidates:
            return candidates[-1]
    return shutil.which("aapt2") or default


AAPT2 = _find_aapt2()

failures = []
notes = []


def fail(msg):
    failures.append(msg)


def run(cmd):
    return subprocess.run(cmd, capture_output=True, text=True)


# ---------------------------------------------------------------- dex
def parse_dex(data):
    """Return (defined_types, referenced_types) as descriptor strings."""
    if len(data) < 112 or not data.startswith(b"dex\n"):
        raise ValueError("bukan file dex")
    (string_ids_size, string_ids_off,
     type_ids_size, type_ids_off) = struct.unpack_from("<IIII", data, 56)
    class_defs_size, class_defs_off = struct.unpack_from("<II", data, 96)

    def read_string(idx):
        off = struct.unpack_from("<I", data, string_ids_off + idx * 4)[0]
        # uleb128 panjang, lalu byte MUTF-8 null-terminated.
        pos = off
        while data[pos] & 0x80:
            pos += 1
        pos += 1
        end = data.index(b"\x00", pos)
        return data[pos:end].decode("utf-8", "replace")

    referenced = set()
    type_desc = []
    for i in range(type_ids_size):
        desc_idx = struct.unpack_from(
            "<I", data, type_ids_off + i * 4)[0]
        desc = read_string(desc_idx)
        type_desc.append(desc)
        referenced.add(desc)
    defined = set()
    for i in range(class_defs_size):
        class_idx = struct.unpack_from(
            "<I", data, class_defs_off + i * 32)[0]
        defined.add(type_desc[class_idx])
    return defined, referenced


def descriptor(class_name):
    return "L" + class_name.replace(".", "/") + ";"


# ------------------------------------------------------------- manifest
def manifest_elements(apk):
    """Parse `aapt2 dump xmltree` -> list of (element, {attr: value})."""
    out = run([AAPT2, "dump", "xmltree", apk, "--file",
               "AndroidManifest.xml"])
    if out.returncode != 0:
        fail("aapt2 dump xmltree gagal: " + out.stderr.strip()[:200])
        return []
    elements = []
    current = None
    for line in out.stdout.splitlines():
        m = re.search(r"E: ([\w.-]+) \(line=", line)
        if m:
            current = (m.group(1), {})
            elements.append(current)
            continue
        m = re.search(r'A: [^=]*?([\w.-]+)(?:\(0x[0-9a-fA-F]+\))?=(.*)$', line)
        if m and current is not None:
            value = m.group(2).strip()
            q = re.match(r'"([^"]*)"', value)
            current[1][m.group(1)] = q.group(1) if q else value
    return elements


def main():
    if len(sys.argv) < 2:
        print("pakai: verify-apk.py <path.apk>")
        return 2
    apk = sys.argv[1]
    if not os.path.isfile(apk):
        print("FAIL apk tidak ditemukan:", apk)
        return 1

    # Versi yang diharapkan dari gradle (sumber kebenaran bersama).
    gradle = open(os.path.join(ROOT, "app/src/main/java/id/jek/museng/AppVersion.java"), encoding="utf-8").read()
    want_code = re.search(r"CODE = (\d+)", gradle).group(1)
    want_name = re.search(r'NAME = "([^"]+)"', gradle).group(1)

    with zipfile.ZipFile(apk) as z:
        names = z.namelist()
        dex_names = sorted(
            (n for n in names if re.fullmatch(r"classes\d*\.dex", n)),
            key=lambda n: int(re.search(r"(\d*)", n[7:]).group(1) or 1))
        expected = ["classes.dex"] + [
            "classes%d.dex" % i for i in range(2, len(dex_names) + 1)]
        if dex_names != expected:
            fail("dex tidak berurutan: %s (harap %s)"
                 % (dex_names, expected))
        for required in ("AndroidManifest.xml", "resources.arsc",
                         "assets/bridge.js"):
            if required not in names:
                fail("entri wajib hilang dari APK: " + required)
        defined, referenced = set(), set()
        for dex in dex_names:
            try:
                d, r = parse_dex(z.read(dex))
            except Exception as e:  # dex rusak harus menggagalkan
                fail("dex %s tidak bisa diparse: %s" % (dex, e))
                continue
            overlap = defined & d
            if overlap:
                fail("class terdefinisi ganda antar-dex: %s"
                     % sorted(overlap)[:5])
            defined |= d
            referenced |= r
    notes.append("dex: %d file, %d class terdefinisi, %d tipe "
                 "direferensikan" % (len(dex_names), len(defined),
                                      len(referenced)))

    # Package + versi.
    badging = run([AAPT2, "dump", "badging", apk]).stdout
    m = re.search(r"package: name='([^']+)' versionCode='([^']+)' "
                  r"versionName='([^']+)'", badging)
    if not m:
        fail("badging tidak terbaca")
    else:
        if m.group(1) != "id.jek.museng":
            fail("package salah: " + m.group(1))
        if m.group(2) != want_code or m.group(3) != want_name:
            fail("versi APK %s/%s != gradle %s/%s"
                 % (m.group(2), m.group(3), want_code, want_name))
        notes.append("package %s versionCode %s versionName %s"
                     % m.groups())

    # Versi monoton terhadap rilis sebelumnya (floor).
    floor_path = os.path.join(ROOT, "tests/version-floor.txt")
    if os.path.isfile(floor_path):
        floor = open(floor_path, encoding="utf-8").read().split()
        if len(floor) == 2:
            for f in check_version_monotonic(
                    want_code, want_name, floor[0], floor[1]):
                fail("versi: " + f)
    # Kebijakan manifest hierarki: exported/intent-filter/FGS.
    xmltree = run([AAPT2, "dump", "xmltree", apk, "--file",
                   "AndroidManifest.xml"])
    if xmltree.returncode != 0:
        fail("aapt2 dump xmltree gagal: "
             + xmltree.stderr.strip()[:200])
    else:
        for f in check_manifest(parse_xmltree(xmltree.stdout)):
            fail("manifest: " + f)
        notes.append("kebijakan manifest hierarki OK")
    # Komponen + initializer dari manifest biner.
    elements = manifest_elements(apk)
    pkg = "id.jek.museng"
    components = []
    active_initializers = []
    for element, attrs in elements:
        name = attrs.get("name", "")
        if element in ("activity", "service", "provider", "receiver",
                       "activity-alias") and name:
            full = pkg + name if name.startswith(".") else name
            components.append((element, full))
            if descriptor(full) not in defined:
                fail("komponen manifest %s %s tidak ada di dex"
                     % (element, full))
        if element == "meta-data" and "value" not in attrs \
                and "resource" not in attrs:
            # PackageParser Android menolak APK ini saat install
            # ("mengurai paket"); aapt2 tidak menangkapnya (v4.0.3).
            fail("meta-data %s tanpa android:value/resource" % name)
        if element == "meta-data" and attrs.get("value") == "androidx.startup":
            active_initializers.append(name)
            if descriptor(name) not in defined:
                fail("initializer aktif %s tidak ada di dex" % name)
    for forbidden in ("androidx.emoji2.text.EmojiCompatInitializer",
                      "androidx.profileinstaller.ProfileInstallerInitializer"):
        if forbidden in active_initializers:
            fail("initializer terlarang aktif lagi: " + forbidden)
    if ("androidx.lifecycle.ProcessLifecycleInitializer"
            not in active_initializers):
        fail("ProcessLifecycleInitializer hilang dari startup provider")
    notes.append("komponen manifest: %d, initializer aktif: %s"
                 % (len(components), ", ".join(active_initializers)))

    # Referensi tipe library/app yang harus terdefinisi di dex.
    # android.*/java.* disediakan framework, tidak dicek.
    bundled_prefixes = ("Lid/jek/museng/", "Landroidx/",
                        "Lcom/google/android/material/", "Lrikka/",
                        "Ldev/rikka/")
    missing = sorted(
        t for t in referenced
        if t.startswith(bundled_prefixes) and t not in defined)
    # Tipe array dsb tidak diawali L; inner class tetap harus ada.
    if missing:
        fail("%d tipe direferensikan tapi tidak terdefinisi, mis. %s"
             % (len(missing), missing[:8]))

    # Class top-level source app harus ada di dex.
    src_root = os.path.join(ROOT, "app/src/main/java")
    app_classes = []
    r_refs = set()
    for dirpath, _dirs, files in os.walk(src_root):
        for f in files:
            if not f.endswith(".java"):
                continue
            path = os.path.join(dirpath, f)
            rel = os.path.relpath(path, src_root)
            cls = rel[:-len(".java")].replace(os.sep, ".")
            app_classes.append(cls)
            if descriptor(cls) not in defined:
                fail("class source %s tidak ada di dex" % cls)
            text = open(path, encoding="utf-8").read()
            # (?<![\w.]) mengecualikan android.R.* (framework).
            for rtype, rname in re.findall(
                    r"(?<![\w.])R\.(\w+)\.(\w+)", text):
                r_refs.add((rtype, rname))
    notes.append("class app: %d" % len(app_classes))

    # Resource yang dipakai source harus ada di APK.
    res_dump = run([AAPT2, "dump", "resources", apk]).stdout
    res_names = set(re.findall(r"resource 0x[0-9a-f]+ ([\w.]+)/([\w.]+)",
                               res_dump))
    # R.id dari library (mis. menu) ikut terdaftar; yang dicek semua
    # referensi R.* di source app.
    missing_res = sorted(r for r in r_refs if r not in res_names)
    if missing_res:
        fail("resource dipakai source tapi hilang: %s" % missing_res[:8])
    notes.append("referensi R.* source: %d, resource APK: %d"
                 % (len(r_refs), len(res_names)))

    for note in notes:
        print("  " + note)
    if failures:
        for f in failures:
            print("FAIL " + f)
        print("VERIFY_APK_FAILED (%d)" % len(failures))
        return 1
    print("VERIFY_APK_OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
