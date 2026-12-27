package id.jek.museng;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * JVM harness for ApproveAllPolicy (satu tombol semua izin v4.2.0).
 * Run: javac -d /tmp/aap-test app/src/main/java/id/jek/museng/ApproveAllPolicy.java \
 *        tests/ApproveAllPolicyTest.java && java -cp /tmp/aap-test id.jek.museng.ApproveAllPolicyTest
 */
public class ApproveAllPolicyTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    static ApproveAllPolicy.Candidate c(String id, boolean pending,
                                        boolean warm, long last) {
        return new ApproveAllPolicy.Candidate(id, pending, warm, last);
    }

    public static void main(String[] args) {
        // Urutan: pending diketahui dulu, lalu hangat, lalu tidur
        // terakhir aktif. Duplikat runtuh ke posisi terbaik.
        List<String> order = ApproveAllPolicy.order(Arrays.asList(
                c("tidur-lama", false, false, 100),
                c("hangat", false, true, 50),
                c("pending", true, false, 10),
                c("tidur-baru", false, false, 900),
                c("hangat", false, true, 50),
                c("", true, true, 999)));
        check("urutan pending>hangat>tidur terbaru",
                order.equals(Arrays.asList(
                        "pending", "hangat", "tidur-baru", "tidur-lama")));

        // Tidak reentrant: start kedua ditolak selagi berjalan.
        ApproveAllPolicy.Sweep s = new ApproveAllPolicy.Sweep(
                Arrays.asList("a", "b", "c"));
        check("start pertama diterima", s.start());
        check("start kedua ditolak (tidak reentrant)", !s.start());
        check("current a posisi 1/3",
                "a".equals(s.current()) && s.position() == 1 && s.total() == 3);

        // Sensitif dilewati + dicatat, antrean lanjut.
        String next = s.recordAndNext("Akun A",
                ApproveAllPolicy.Outcome.SENSITIVE);
        check("sensitif lanjut ke b", "b".equals(next));
        check("log sensitif tercatat",
                s.log().get(0).contains("sensitif, dilewati"));

        // Timeout dicatat, akun terakhir mengakhiri sweep.
        next = s.recordAndNext("Akun B", ApproveAllPolicy.Outcome.TIMEOUT);
        check("timeout lanjut ke c", "c".equals(next));
        next = s.recordAndNext("Akun C", ApproveAllPolicy.Outcome.APPROVED);
        check("selesai: next null dan tidak running",
                next == null && !s.isRunning());
        check("ringkasan jujur semua ember",
                s.summary().equals(
                        "1 disetujui, 1 sensitif dilewati, 1 timeout."));

        // Stop: sisa akun dihitung dihentikan, bukan hilang diam-diam.
        ApproveAllPolicy.Sweep s2 = new ApproveAllPolicy.Sweep(
                Arrays.asList("a", "b", "c", "d"));
        s2.start();
        s2.recordAndNext("A", ApproveAllPolicy.Outcome.APPROVED);
        s2.requestStop();
        check("stop tercatat", s2.isStopRequested());
        String after = s2.recordAndNext("B",
                ApproveAllPolicy.Outcome.NONE);
        check("stop mengakhiri antrean", after == null && !s2.isRunning());
        check("sisa 2 akun dihitung dihentikan",
                s2.summary().contains("2 dihentikan"));

        // Antrean kosong tidak bisa start; record setelah selesai aman.
        ApproveAllPolicy.Sweep empty = new ApproveAllPolicy.Sweep(
                Collections.emptyList());
        check("antrean kosong ditolak", !empty.start());
        check("record tanpa running aman",
                empty.recordAndNext("X",
                        ApproveAllPolicy.Outcome.APPROVED) == null);

        // Belum termuat + perlu login tampil di ringkasan apa adanya.
        ApproveAllPolicy.Sweep s3 = new ApproveAllPolicy.Sweep(
                Arrays.asList("a", "b"));
        s3.start();
        s3.recordAndNext("A", ApproveAllPolicy.Outcome.NOT_LOADED);
        s3.recordAndNext("B", ApproveAllPolicy.Outcome.NEEDS_LOGIN);
        check("belum termuat + perlu login jujur",
                s3.summary().equals("1 belum termuat, 1 perlu login."));

        System.out.println("APPROVE_ALL_POLICY_OK " + passed + " checks");
    }
}
