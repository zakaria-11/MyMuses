package id.jek.museng;

/**
 * SATU sumber versi My Muses. Gradle (app/build.gradle.kts) dan
 * build-manual.sh membaca file ini; kode memakai konstanta ini;
 * tests/check-version.py gagal bila README/kode lain menyimpang.
 * Naikkan versi HANYA di sini (+ judul README).
 */
public final class AppVersion {
    public static final int CODE = 432;
    public static final String NAME = "4.3.2";

    private AppVersion() { }
}
