#!/usr/bin/env python3
"""Kunci regresi statis untuk bug yang sudah diperbaiki.

Tiap cek menamai bug-nya; bila pola perbaikan hilang dari kode,
gate gagal sebelum build. Ini pelengkap tes JVM/bridge, bukan
pengganti uji HP fisik.
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAIN = "app/src/main/java/id/jek/museng/MainActivity.java"
BRIDGE = "app/src/main/assets/bridge.js"


def read(rel):
    with open(os.path.join(ROOT, rel), encoding="utf-8") as f:
        return f.read()


CHECKS = []


def check(name, cond):
    CHECKS.append((name, bool(cond)))


BANNED_INSETS_API = "getInsets" + "IgnoringVisibility"
HELPER = "app/src/main/java/id/jek/museng/ImeInsetsWatcher.java"


def scan_insets(files):
    """files: dict path->isi. Kembalikan daftar pelanggaran."""
    bad = []
    for path, text in files.items():
        if BANNED_INSETS_API in text:
            bad.append(path + ": API insets maksimum terlarang")
        for token in ("fitsSystemWindows", "adjustPan",
                      "SOFT_INPUT_ADJUST_PAN"):
            if token in text:
                bad.append(path + ": " + token + " terlarang")
        if path != HELPER:
            if "setOnApplyWindowInsetsListener" in text:
                bad.append(path + ": listener insets di luar helper")
            if ".getInsets(" in text:
                bad.append(path + ": getInsets di luar helper")
            if "WindowInsetsAnimationCompat" in text:
                bad.append(path + ": animasi insets di luar helper")
    return bad


def collect_insets_files():
    files = {}
    for base in ("app/src/main/java", "app/src/main/res"):
        for dirpath, _dirs, names in os.walk(os.path.join(ROOT, base)):
            for name in names:
                full = os.path.join(dirpath, name)
                rel = os.path.relpath(full, ROOT)
                with open(full, encoding="utf-8",
                          errors="replace") as f:
                    files[rel] = f.read()
    files["app/src/main/AndroidManifest.xml"] = read(
        "app/src/main/AndroidManifest.xml")
    return files


def main():
    main_java = read(MAIN)
    bridge = read(BRIDGE)
    store = read("app/src/main/java/id/jek/museng/Store.java")
    team = read("app/src/main/java/id/jek/museng/TeamData.java")
    manifest = read("app/src/main/AndroidManifest.xml")

    # --- Audit keamanan v4.3.0 ---
    check("HIGH intent: token internal diverifikasi",
          "InternalIntentAuth" in main_java
          and "intentInjectionBlocked" in main_java)
    check("HIGH intent: approve_all via intent tetap konfirmasi",
          "confirmApproveAll" in main_java)
    check("MEDIUM proxy fail-closed: tanpa addDirect",
          ".addDirect(" not in main_java)
    check("MEDIUM proxy: load pertama ditunda pendingProxyLoadIds",
          "pendingProxyLoadIds" in main_java)
    check("LOW bridge: gerbang eksak BridgeGatePolicy",
          "BridgeGatePolicy.accepts(json)" in main_java
          and 'contains("\\"blob_download\\"")' not in main_java)
    check("blob registry: cap byte 25MB + tertua dibuang",
          "BLOB_REGISTRY_MAX_BYTES" in bridge
          and "blobRegistryBytes" in bridge)
    check("proxy latar: warm-up+approve-all ensureProxy",
          main_java.count("ensureProxyForBackground(") >= 3
          and "proxy tidak terpasang" in main_java
          and "restoreActiveProxy" in main_java)
    intent_auth = read(
        "app/src/main/java/id/jek/museng/InternalIntentAuth.java")
    check("token intent: per proses, tidak persisten",
          "processToken" in intent_auth
          and "putString(PREF" not in intent_auth
          and "LEGACY_PREF" in intent_auth)
    check("PIN: hasil attach diperiksa fail-closed",
          "boolean attached = attach(rootFrame, lock" in main_java
          and "showLockScreen/attach" in main_java)
    check("LOW blob: decode setelah konfirmasi",
          "confirmDownload" in main_java)

    # --- Bridge Gunakan browser (bukti HP) ---
    check("bridge: label gunakan browser",
          "'gunakan browser'" in bridge)
    check("bridge: jangan gunakan = penolakan",
          "jangan gunakan" in bridge)

    # --- Dedupe approval (perintah Hapus) ---
    check("approval: semua tambah lewat addApproval dedupe",
          "team.approvals.add" not in main_java
          and main_java.count("team.addApproval(") >= 4)
    check("approval: migrasi dedupe+kedaluwarsa saat load",
          "migrateApprovals" in team)
    check("approval: tombol Hapus + Bersihkan semua",
          '"Hapus"' in main_java and '"Bersihkan semua"' in main_java)

    # --- 6 bug fungsional audit ---
    for widget in ("MaterialRadioButton", "MaterialCheckBox",
                   "SwitchMaterial"):
        count = main_java.count(f"new {widget}(this)")
        check(f"radio/checkbox/switch {widget} hanya di helper ber-ID",
              count == 1)
    check("helper radio/check/switch generateViewId",
          main_java.count("View.generateViewId()") >= 3)
    check("onResume render bila data berubah",
          "accountsSignature" in main_java)
    check("reload merge seobjek (ghost toggle)",
          "copyPersistedFrom" in store)
    check("onTrimMemory memakai isTabProtected",
          re.search(r"onTrimMemory.*?isTabProtected\(id\)",
                    main_java, re.S) is not None)
    check("proteksi mencakup warm-up + approve-all sisa",
          "warmRemaining" in main_java
          and "approveRemaining" in main_java
          and "remainingIds()" in main_java)
    check("approve-all Stop dicek di poll",
          main_java.count("isStopRequested()") >= 4)
    check("klik Tinjau dihitung terpisah dari approved",
          "approveAllReviewClicks" in main_java)
    check("deadline approve-all cap keras",
          "approveAllHardDeadline" in main_java
          and "capDeadline" in main_java)
    check("layar PIN opaque",
          "lock.setBackgroundColor(opaque(pal.bg))" in main_java)

    # --- Berikutnya audit ---
    check("file chooser accept ekstensi dipetakan",
          "FileChooserParser.acceptMimes" in main_java)
    check("unduhan IS_PENDING",
          "MediaStore.Downloads.IS_PENDING" in main_java)
    check("dialog unduhan tidak di atas lock screen",
          main_java.count("terkunci — unduhan ditolak") >= 2)
    check("pending-open tidak mencuri layar",
          "screen != Screen.TEAM && screen != Screen.BROWSER"
          in main_java)
    check("akun tidur dibuka ke lastUrl",
          "LinkPolicy.startUrl(a.lastUrl, HOME_URL)" in main_java)
    check("cap akun bukan 50 tersembunyi",
          "accounts.size() < 500" in store)

    # --- Tombol kembali + dialog ---
    check("back dari Web ke HUB (BackPolicy)",
          "BackPolicy" in main_java)
    check("meta-data disabled tidak disentuh",
          'android:value="disabled"' in manifest)

    # --- Bug HP v4.3.1 (panel/guard/composer) ---
    floating = read("app/src/main/java/id/jek/museng/FloatingService.java")
    check("panel clamp di atas nav+keyboard (PanelLayoutPolicy)",
          "PanelLayoutPolicy.clampY" in floating
          and "panelNavReserve" in floating
          and "SOFT_INPUT_ADJUST_RESIZE" in floating
          and "watchPanelInsets" in floating)
    check("panel bisa digeser + posisi tersimpan",
          "makePanelDraggable" in floating
          and "setPanelPos" in floating and "setPanelPos" in store)
    check("guard OFF warna peringatan panel+HUB+dialog",
          "guardWarning" in floating and "guardWarning" in main_java
          and "switchRowConfirmOff" in main_java)
    check("matikan guard wajib konfirmasi",
          "guardNeedsConfirm" in floating
          and "guardNeedsConfirm" in main_java
          and "confirmGuardOffAll" in main_java)
    check("IME target animasi+cache anti-flicker WebView/panel",
          "ImeInsetsWatcher.attach" in main_java
          and "ImeInsetsWatcher.attach" in floating
          and "insetsChanged" in main_java)
    check("composer Tim dipin di luar scroll + IME root",
          "teamComposerBar(room)" in main_java
          and "rootBottomPadding" in main_java
          and "bottomNavVisible" in main_java)

    # --- Celah v4.3.2 -> v4.3.3 ---
    check("WebView minHeight + chrome sembunyi keyboard",
          "MIN_WEB_HEIGHT_DP" in main_java
          and "webChromeVisible" in main_java
          and "browserRail" in main_java
          and "browserUrlRow" in main_java)
    check("dedupe insets semua sisi bars",
          "insetsSignature" in main_java
          and "insetsChanged" in main_java
          and "lastBarsBottomPx" not in main_java)
    check("rotasi clamp bubble+panel",
          "onConfigurationChanged" in floating
          and "clampBubble()" in floating
          and "relayoutPanel()" in floating)
    check("bubble cadangan bottom nav",
          "panelNavReserve(), 0" in floating)
    check("lebar panel density float",
          "panelWidthDp" in floating
          and "densityDpi / 160" not in floating)
    check("guardConfirmAt nol saat panel tutup",
          "guardConfirmAt = 0;" in floating.split(
              "private void closePanel()")[1][:400])
    check("label guard in-place tanpa rebuild panel",
          "refreshQuickButton" in floating
          and "togglePanel" not in floating.split(
              "private View automationQuick()")[1].split(
              "private String autoLabel()")[0])
    check("strip Siap jujur tanpa grid sehat",
          "HubPolicy.strip" in main_java
          and "Semua akun sehat" not in main_java
          and "Grid 6 metrik" not in main_java)
    check("draf+fokus composer Tim selamat render",
          "teamDraft" in main_java
          and "teamComposerFocused" in main_java
          and "fullScroll" in main_java)
    # --- Insets ketat v4.3.4 (crash OEM query IME maksimum) ---
    insets_files = collect_insets_files()
    check("insets: API terlarang absen total + helper tunggal",
          scan_insets(insets_files) == [])
    check("insets: fixture listener mentah ditolak gate",
          scan_insets({HELPER: "ok",
                       "app/src/main/java/id/jek/museng/Nakal.java":
                       "ViewCompat.setOnApplyWindowInsetsListener"
                       "(v, l); insets.getInsets(1);"})
          != [])
    check("insets: fixture API terlarang ditolak gate",
          scan_insets({"app/src/main/java/id/jek/museng/Nakal.java":
                       "x." + BANNED_INSETS_API + "(1)"}) != [])
    check("manifest adjustResize tepat satu",
          manifest.count('android:windowSoftInputMode="adjustResize"')
          == 1
          and manifest.count("windowSoftInputMode") == 1)
    watcher = read(HELPER)
    check("watcher upperBound+cache orientasi+settle 160ms",
          "getUpperBound" in watcher
          and "cacheByOrientation" in watcher
          and "SETTLE_MS" in watcher
          and "settleCorrection" in watcher)
    build_manual = read("build-manual.sh")
    check("keystore hilang gagal keras",
          "ALLOW_NEW_KEYSTORE" in build_manual
          and "keystore" in build_manual
          and "exit 1" in build_manual)
    run_all = read("tests/run-all.sh")
    check("gate signer tunggal + zipalign + fixture manifest",
          "jumlah signer" in run_all and "zipalign" in run_all
          and "test_manifest_policy.py" in run_all)

    failed = [n for n, ok in CHECKS if not ok]
    for name, ok in CHECKS:
        print(("OK " if ok else "FAIL ") + name)
    if failed:
        print(f"CHECK_REGRESSIONS_FAILED {len(failed)}")
        return 1
    print(f"CHECK_REGRESSIONS_OK {len(CHECKS)} checks")
    return 0


if __name__ == "__main__":
    sys.exit(main())
