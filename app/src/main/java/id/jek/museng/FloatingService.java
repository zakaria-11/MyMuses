package id.jek.museng;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.ContextThemeWrapper;

import androidx.core.widget.NestedScrollView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

/**
 * Floating chat session: a draggable bubble over other apps.
 * Tap to open a small panel: switch account, send a quick prompt,
 * toggle automation for the selected account.
 */
public class FloatingService extends Service {

    public static final String ACTION_STOP = "id.jek.museng.FLOATING_STOP";

    private WindowManager wm;
    private View bubble;
    private View panel;
    private WindowManager.LayoutParams bubbleParams;
    private WindowManager.LayoutParams panelParams;
    private Store store;
    private Ui.Palette pal;
    private String selectedAccountId;
    private final android.os.Handler handler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    // While the panel is open, re-check the PIN grace period so the
    // panel closes itself the moment it expires (S1).
    private final Runnable pinWatch = new Runnable() {
        @Override
        public void run() {
            if (panel == null) return;
            if (store != null && store.pinCurrentlyLocked()) {
                closePanel();
                Toast.makeText(FloatingService.this,
                        "Panel terkunci lagi (PIN kedaluwarsa)",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            handler.postDelayed(this, 5000);
        }
    };

    private void closePanel() {
        handler.removeCallbacks(pinWatch);
        removeView(panel);
        panel = null;
    }

    /** Every panel action re-checks the PIN lock (S1): opening the
     *  panel while unlocked must not grant actions after expiry. */
    private boolean guardPanelAction() {
        store = new Store(this);
        if (store.pinCurrentlyLocked()) {
            closePanel();
            Toast.makeText(this, "My Muses terkunci — buka aplikasi "
                    + "dan masukkan PIN dulu", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private int screenWidth() {
        return getResources().getDisplayMetrics().widthPixels;
    }

    private int screenHeight() {
        return getResources().getDisplayMetrics().heightPixels;
    }

    private void clampBubble() {
        int size = Ui.dp(this, 56);
        bubbleParams.x = Math.max(0,
                Math.min(bubbleParams.x, screenWidth() - size));
        bubbleParams.y = Math.max(0,
                Math.min(bubbleParams.y, screenHeight() - size));
    }

    private void clampPanel(int widthDp) {
        int w = Ui.dp(this, widthDp);
        panelParams.x = Math.max(0,
                Math.min(panelParams.x, Math.max(0, screenWidth() - w)));
        panelParams.y = Math.max(0, Math.min(panelParams.y,
                Math.max(0, screenHeight() - Ui.dp(this, 200))));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        CrashLog.install(this);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // v4.0.3: dibungkus menyeluruh. Service ini bisa di-restart
        // sistem (START_STICKY) tanpa activity; exception di sini
        // (Store/palette/bubble) tidak boleh membunuh proses, dan
        // startForeground harus dicoba pertama supaya tidak kena
        // ForegroundServiceDidNotStartInTime.
        try {
            if (intent != null && ACTION_STOP.equals(intent.getAction())) {
                try { stopForeground(true); } catch (Throwable ignored) { }
                stopSelf();
                return START_NOT_STICKY;
            }
            if (bubble == null) {
                if (!startForegroundNotification()) {
                    stopSelf();
                    return START_NOT_STICKY;
                }
                store = new Store(this);
                pal = new Ui.Palette(store.themePreset(), 100);
                selectedAccountId = store.lastAccountId();
                showBubble();
            }
            return START_STICKY;
        } catch (Throwable t) {
            CrashLog.record(this, "FloatingService.onStartCommand", t);
            try { stopSelf(); } catch (Throwable ignored) { }
            return START_NOT_STICKY;
        }
    }

    @Override
    public void onDestroy() {
        try {
            handler.removeCallbacksAndMessages(null);
            removeView(panel);
            removeView(bubble);
            panel = null;
            bubble = null;
        } catch (Throwable ignored) { }
        super.onDestroy();
    }

    private void removeView(View v) {
        if (v != null && wm != null) {
            try {
                wm.removeView(v);
            } catch (Throwable ignored) { }
        }
    }

    /** false bila startForeground gagal total: pemanggil stopSelf
     *  agar sistem tidak membunuh proses (FGS tidak pernah start). */
    private boolean startForegroundNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.createNotificationChannel(new NotificationChannel(
                        "museng_floating", "Sesi mengambang",
                        NotificationManager.IMPORTANCE_LOW));
            }
            Intent open = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 7, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification notification = new Notification.Builder(this, "museng_floating")
                    .setSmallIcon(android.R.drawable.stat_notify_chat)
                    .setContentTitle("My Muses mengambang")
                    .setContentText("Ketuk bubble untuk pindah akun / kirim prompt")
                    .setContentIntent(pi)
                    .build();
            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    startForeground(42, notification,
                            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                    return true;
                } catch (Throwable t) {
                    // OEM menolak tipe FGS: coba tanpa tipe di bawah.
                }
            }
            startForeground(42, notification);
            return true;
        } catch (Throwable t) {
            CrashLog.record(this, "FloatingService.startForeground", t);
            return false;
        }
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void showBubble() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izin tampil di atas aplikasi lain belum diberikan",
                    Toast.LENGTH_LONG).show();
            stopSelf();
            return;
        }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        TextView b = new TextView(this);
        b.setText("⚡");
        b.setTextSize(24);
        b.setTextColor(pal.onAccent);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.circle(pal.accent));
        b.setElevation(Ui.dp(this, 8));
        int size = Ui.dp(this, 56);
        bubbleParams = new WindowManager.LayoutParams(
                size, size, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = Ui.dp(this, 16);
        bubbleParams.y = Ui.dp(this, 220);
        bubble = b;
        b.setFilterTouchesWhenObscured(true);
        b.setOnTouchListener(new DragListener());
        try {
            wm.addView(bubble, bubbleParams);
        } catch (Throwable t) {
            bubble = null;
            Toast.makeText(this, "Bubble gagal ditampilkan",
                    Toast.LENGTH_SHORT).show();
            stopSelf();
        }
    }

    private final class DragListener implements View.OnTouchListener {
        private int startX, startY;
        private float touchX, touchY;
        private boolean moved;

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startX = bubbleParams.x;
                    startY = bubbleParams.y;
                    touchX = event.getRawX();
                    touchY = event.getRawY();
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int dx = (int) (event.getRawX() - touchX);
                    int dy = (int) (event.getRawY() - touchY);
                    if (Math.abs(dx) > 12 || Math.abs(dy) > 12) moved = true;
                    if (moved) {
                        bubbleParams.x = startX + dx;
                        bubbleParams.y = startY + dy;
                        clampBubble();
                        try {
                            wm.updateViewLayout(bubble, bubbleParams);
                        } catch (Throwable ignored) { }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (!moved) togglePanel();
                    return true;
                default:
                    return false;
            }
        }
    }

    private void togglePanel() {
        if (panel != null) {
            closePanel();
            return;
        }
        store = new Store(this); // fresh accounts/status
        pal = new Ui.Palette(store.themePreset(), 100);

        // M2: the bubble honours the same PIN lock as the app. While
        // locked it shows no account names and cannot toggle automation.
        if (store.pinCurrentlyLocked()) {
            LinearLayout lockedCol = Ui.column(this);
            lockedCol.setBackground(Ui.rounded(pal.surface, pal.border, 18, this));
            lockedCol.setPadding(Ui.dp(this, 16), Ui.dp(this, 14),
                    Ui.dp(this, 16), Ui.dp(this, 14));
            lockedCol.setElevation(Ui.dp(this, 10));
            lockedCol.addView(Ui.text(this, "My Muses terkunci", 16, pal.text, true));
            TextView lockedSub = Ui.text(this,
                    "Buka aplikasi dan masukkan PIN dulu untuk memakai panel ini.",
                    13, pal.muted, false);
            lockedSub.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
            lockedCol.addView(lockedSub);
            MaterialButton openApp = smallButton("Buka aplikasi");
            openApp.setOnClickListener(v -> {
                Intent intent = new Intent(this, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                togglePanel();
            });
            lockedCol.addView(openApp);
            panel = lockedCol;
            lockedCol.setFilterTouchesWhenObscured(true);
            lockedCol.setOnTouchListener((v, event) -> {
                if (event.getAction() == MotionEvent.ACTION_OUTSIDE) {
                    closePanel();
                    return true;
                }
                return false;
            });
            panelParams = new WindowManager.LayoutParams(
                    Ui.dp(this, 300), WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayType(),
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | (store.secureScreen()
                                    ? WindowManager.LayoutParams.FLAG_SECURE : 0),
                    PixelFormat.TRANSLUCENT);
            panelParams.gravity = Gravity.TOP | Gravity.START;
            panelParams.x = bubbleParams.x - Ui.dp(this, 40);
            panelParams.y = bubbleParams.y + Ui.dp(this, 64);
            clampPanel(300);
            try {
                wm.addView(panel, panelParams);
            } catch (Throwable t) {
                panel = null;
            }
            return;
        }
        if (selectedAccountId == null || store.byId(selectedAccountId) == null) {
            selectedAccountId = store.lastAccountId();
        }

        LinearLayout col = Ui.column(this);
        col.setBackground(Ui.rounded(pal.surface, pal.border, 18, this));
        col.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        col.setElevation(Ui.dp(this, 10));

        LinearLayout header = Ui.row(this);
        header.addView(Ui.text(this, "Sesi Mengambang", 16, pal.text, true), Ui.weight());
        TextView close = Ui.text(this, "✕", 16, pal.muted, true);
        close.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        close.setOnClickListener(v -> togglePanel());
        header.addView(close);
        col.addView(header);

        if (store.accounts.isEmpty()) {
            col.addView(Ui.text(this, "Belum ada akun. Tambah dulu di aplikasi.",
                    13, pal.muted, false));
        }
        for (Store.Account a : store.accounts) {
            LinearLayout row = Ui.row(this);
            row.setPadding(Ui.dp(this, 8), Ui.dp(this, 7), Ui.dp(this, 8), Ui.dp(this, 7));
            boolean selected = a.id.equals(selectedAccountId);
            row.setBackground(Ui.rounded(
                    selected ? pal.surfaceAlt : pal.surface,
                    selected ? pal.accent : pal.border, 12, this));
            row.addView(Ui.avatar(this, a.name, a.color, 34));
            LinearLayout texts = Ui.column(this);
            texts.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 6), 0);
            texts.addView(Ui.text(this, a.name, 14, pal.text, true));
            String bot = store.runtimeStatus(a.id);
            String status = "working".equals(bot) ? "Sedang bekerja…"
                    : "needs_auth".equals(bot) || "logged_out".equals(a.authState)
                            ? "Perlu login"
                            : "authenticated".equals(a.authState) ? "Sudah login" : "Siap";
            texts.addView(Ui.text(this, status, 12, pal.muted, false));
            row.addView(texts, Ui.weight());
            MaterialButton open = smallButton("Buka");
            open.setOnClickListener(v -> {
                if (!guardPanelAction()) return;
                selectedAccountId = a.id;
                openAccount(a.id, null);
            });
            row.addView(open);
            row.setOnClickListener(v -> {
                if (!guardPanelAction()) return;
                selectedAccountId = a.id;
                togglePanel();
                togglePanel();
            });
            LinearLayout.LayoutParams lp = Ui.matchWrap();
            lp.topMargin = Ui.dp(this, 6);
            row.setLayoutParams(lp);
            col.addView(row);
        }

        TextInputEditText prompt = new TextInputEditText(themed());
        prompt.setHint("Prompt cepat untuk akun terpilih…");
        prompt.setHintTextColor(pal.muted);
        prompt.setTextColor(pal.text);
        prompt.setBackground(Ui.rounded(pal.surfaceAlt, pal.border, 10, this));
        prompt.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        prompt.setMinLines(2);
        LinearLayout.LayoutParams plp = Ui.matchWrap();
        plp.topMargin = Ui.dp(this, 10);
        prompt.setLayoutParams(plp);
        col.addView(prompt);

        LinearLayout actions = Ui.row(this);
        actions.setPadding(0, Ui.dp(this, 10), 0, 0);
        MaterialButton send = smallButton("Isi ke akun");
        send.setOnClickListener(v -> {
            if (!guardPanelAction()) return;
            String text = prompt.getText().toString().trim();
            if (text.isEmpty() || selectedAccountId == null) {
                Toast.makeText(this, "Pilih akun dan isi prompt dulu",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            openAccount(selectedAccountId, text);
        });
        actions.addView(send, Ui.weight());
        MaterialButton auto = smallButton(autoLabel());
        auto.setOnClickListener(v -> {
            if (!guardPanelAction()) return;
            // Reload right before saving so a toggle here cannot
            // overwrite changes MainActivity made meanwhile (H2).
            store = new Store(this);
            Store.Account a = store.byId(selectedAccountId);
            if (a == null) return;
            boolean anyOn = a.autoApprove
                    || !"off".equals(a.autoChoiceMode)
                    || a.autoContinue || a.autoRetry;
            if (anyOn) {
                // Honest OFF: every automation stops, including
                // continue/retry. An aggressive choice mode is
                // switched off explicitly, never silently rewritten
                // to safe while claiming ON (M16).
                a.autoApprove = false;
                a.autoChoiceMode = "off";
                a.autoContinue = false;
                a.autoRetry = false;
                store.saveAccounts();
                auto.setText(autoLabel());
                Toast.makeText(this, "Semua otomasi " + a.name
                        + " mati (izin, pilihan, lanjut, retry)",
                        Toast.LENGTH_SHORT).show();
            } else {
                a.autoApprove = true;
                a.autoChoiceMode = "safe";
                // autoContinue/autoRetry stay off; the label says
                // "sebagian" so ON never overclaims.
                store.saveAccounts();
                auto.setText(autoLabel());
                Toast.makeText(this, "Otomasi " + a.name
                        + " aktif sebagian: izin + pilihan aman. "
                        + "Lanjut/retry tetap mati.",
                        Toast.LENGTH_SHORT).show();
            }
        });
        actions.addView(auto, Ui.weight());
        col.addView(actions);

        MaterialButton stop = smallButton("Matikan bubble");
        stop.setOnClickListener(v -> stopSelf());
        LinearLayout.LayoutParams slp = Ui.matchWrap();
        slp.topMargin = Ui.dp(this, 8);
        stop.setLayoutParams(slp);
        col.addView(stop);

        final int maxPanelHeight = Math.min(Ui.dp(this, 560),
                (int) (screenHeight() * 0.82f));
        NestedScrollView scroll = new NestedScrollView(this) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int capped = MeasureSpec.makeMeasureSpec(
                        maxPanelHeight, MeasureSpec.AT_MOST);
                super.onMeasure(widthSpec, capped);
            }
        };
        scroll.addView(col);
        scroll.setFilterTouchesWhenObscured(true);
        scroll.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_OUTSIDE) {
                closePanel();
                return true;
            }
            return false;
        });
        panel = scroll;
        panelParams = new WindowManager.LayoutParams(
                Ui.dp(this, 320),
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | (store.secureScreen()
                                ? WindowManager.LayoutParams.FLAG_SECURE : 0),
                PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.START;
        panelParams.x = bubbleParams.x - Ui.dp(this, 40);
        panelParams.y = bubbleParams.y + Ui.dp(this, 64);
        clampPanel(320);
        panelParams.y = Math.min(panelParams.y,
                Math.max(0, screenHeight() - maxPanelHeight));
        try {
            wm.addView(panel, panelParams);
            handler.removeCallbacks(pinWatch);
            handler.postDelayed(pinWatch, 5000);
        } catch (Throwable t) {
            panel = null;
            Toast.makeText(this, "Panel mengambang gagal dibuka", Toast.LENGTH_SHORT).show();
        }
    }

    private String autoLabel() {
        Store.Account a = store == null ? null
                : store.byId(selectedAccountId);
        if (a == null) return "⚡ Auto OFF";
        boolean anyOn = a.autoApprove || !"off".equals(a.autoChoiceMode)
                || a.autoContinue || a.autoRetry;
        boolean allOn = a.autoApprove && !"off".equals(a.autoChoiceMode)
                && a.autoContinue && a.autoRetry;
        if (allOn) return "⚡ Auto ON";
        return anyOn ? "⚡ Auto sebagian" : "⚡ Auto OFF";
    }

    /** Panel hidup di window overlay: widget Material butuh
     *  konteks bertema aplikasi, bukan konteks Service polos. */
    private Context themed() {
        return new ContextThemeWrapper(this, R.style.AppTheme);
    }

    private MaterialButton smallButton(String label) {
        MaterialButton b = new MaterialButton(themed());
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(pal.text);
        b.setBackgroundTintList(ColorStateList.valueOf(pal.surfaceAlt));
        b.setStrokeColor(ColorStateList.valueOf(pal.border));
        b.setStrokeWidth(Math.max(1, Ui.dp(this, 1)));
        b.setCornerRadius(Ui.dp(this, 10));
        b.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        return b;
    }

    private void openAccount(String accountId, String fillText) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("openAccountId", accountId);
        if (fillText != null) intent.putExtra("fillText", fillText);
        startActivity(intent);
        closePanel();
    }
}
