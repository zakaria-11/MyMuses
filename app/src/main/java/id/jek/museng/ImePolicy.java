package id.jek.museng;

/**
 * Logika murni target tinggi keyboard (v4.3.4). API query
 * insets maksimum IME dibuang total karena crash di OEM
 * (IllegalArgumentException "Unable to query maximum insets
 * for IME", HP v4.3.3). Target diambil dari upperBound
 * animasi insets + cache per orientasi + koreksi settle.
 */
public final class ImePolicy {

    /** Jeda settle setelah animasi/apply terakhir (ms). */
    public static final long SETTLE_MS = 160L;

    private ImePolicy() { }

    /** Target dari upperBound animasi; upperBound kosong
     *  (OEM tanpa animasi) memakai cache orientasi. */
    public static int animationTarget(int upperBoundPx,
                                      int cachedPx) {
        if (upperBoundPx > 0) return upperBoundPx;
        return Math.max(0, cachedPx);
    }

    /** Target saat insets biasa tiba tanpa animasi berjalan:
     *  cache orientasi didahulukan (anti-flicker, satu layout),
     *  belum ada cache memakai nilai terlihat saat ini. */
    public static int applyTarget(boolean imeVisible,
                                  int visiblePx, int cachedPx,
                                  int currentTargetPx) {
        if (!imeVisible) return 0;
        if (currentTargetPx > 0) return currentTargetPx;
        if (cachedPx > 0) return cachedPx;
        return Math.max(0, visiblePx);
    }

    /** Koreksi settle 160ms: nilai terlihat akhir yang beda
     *  dari target melebihi ambang menggantikan target;
     *  selisih kecil diabaikan agar tidak flicker. Keyboard
     *  tertutup (0) selalu menang. */
    public static int settleCorrection(int currentTargetPx,
                                       int settledVisiblePx,
                                       int thresholdPx) {
        if (settledVisiblePx <= 0) return 0;
        if (currentTargetPx <= 0) return settledVisiblePx;
        int diff = Math.abs(settledVisiblePx - currentTargetPx);
        return diff > Math.max(0, thresholdPx)
                ? settledVisiblePx : currentTargetPx;
    }

    /** Cache tinggi keyboard per orientasi hanya diperbarui
     *  nilai positif yang terbukti terlihat. */
    public static int cacheUpdate(int cachedPx, int observedPx) {
        return observedPx > 0 ? observedPx : Math.max(0, cachedPx);
    }

    /** Indeks cache: 0 portrait, 1 landscape. */
    public static int orientationIndex(boolean landscape) {
        return landscape ? 1 : 0;
    }
}
