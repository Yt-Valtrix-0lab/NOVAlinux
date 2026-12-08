package nova.kernel.app;

import android.animation.ValueAnimator;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.FastOutSlowInInterpolator;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

/**
 * NOVA KERNEL control panel.
 *
 * Row 1 - KERNEL VERSION : real /proc data + live-detail switch
 * Row 2 - ROOT PERMISSION : real "su -c id" probe + on/off switch
 * Row 3 - AUTO PERMISSION : auto-requests root at launch + on/off switch
 */
public class MainActivity extends AppCompatActivity {

    private static final String PREFS = "nova_kernel_prefs";
    private static final String KEY_KERNEL_DETAIL = "kernel_detail";
    private static final String KEY_AUTO_PERMISSION = "auto_permission";
    private static final long ROOT_TIMEOUT_MS = 10_000L;

    private static final int DOT_IDLE = 0xFF64748B;
    private static final int DOT_CHECKING = 0xFF22D3EE;
    private static final int DOT_GRANTED = 0xFF22C55E;
    private static final int DOT_DENIED = 0xFFEF4444;
    private static final int DOT_WARN = 0xFFF59E0B;

    private View header, headerDot, cardKernel, cardRoot, cardAuto, footer;
    private View kernelDetail;
    private TextView kernelValue, kernelSub, kernelCmd, kernelUptime, kernelFull;
    private View rootDot;
    private TextView rootStatus, rootDetail;
    private TextView autoStatus;
    private NovaToggle tgKernel, tgRoot, tgAuto;

    private SharedPreferences prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Runnable uptimeTick;
    private ValueAnimator headerPulse, statusPulse;
    private boolean checking = false;
    private int rootSeq = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        header = findViewById(R.id.header);
        headerDot = findViewById(R.id.headerDot);
        cardKernel = findViewById(R.id.cardKernel);
        cardRoot = findViewById(R.id.cardRoot);
        cardAuto = findViewById(R.id.cardAuto);
        footer = findViewById(R.id.footer);

        kernelDetail = findViewById(R.id.kernelDetail);
        kernelValue = findViewById(R.id.kernelValue);
        kernelSub = findViewById(R.id.kernelSub);
        kernelCmd = findViewById(R.id.kernelCmd);
        kernelUptime = findViewById(R.id.kernelUptime);
        kernelFull = findViewById(R.id.kernelFull);

        rootDot = findViewById(R.id.rootDot);
        rootStatus = findViewById(R.id.rootStatus);
        rootDetail = findViewById(R.id.rootDetail);
        autoStatus = findViewById(R.id.autoStatus);

        tgKernel = findViewById(R.id.tgKernel);
        tgRoot = findViewById(R.id.tgRoot);
        tgAuto = findViewById(R.id.tgAuto);

        // ---- Real kernel data, read straight from procfs ----
        kernelValue.setText(KernelInfo.shortVersion());
        kernelCmd.setText(KernelInfo.cmdline());
        kernelFull.setText(KernelInfo.fullVersion());

        // ---- Row 1: kernel detail switch ----
        tgKernel.setOnCheckedChangeListener((btn, on) -> applyKernelDetail(on));
        tgKernel.setChecked(prefs.getBoolean(KEY_KERNEL_DETAIL, true));

        // ---- Row 2: root permission switch (real su probe) ----
        tgRoot.setOnCheckedChangeListener((btn, on) -> {
            if (on) {
                runRootCheck();
            } else {
                rootSeq++;                       // invalidate any in-flight result
                checking = false;
                stopStatusPulse();
                setDotColor(DOT_IDLE);
                rootStatus.setText("Not requested");
                rootDetail.setText("Switch ON to run a real su -c id check");
            }
        });
        setDotColor(DOT_IDLE);
        rootStatus.setText("Not requested");
        rootDetail.setText("Switch ON to run a real su -c id check");

        // ---- Row 3: auto permission switch (persisted) ----
        tgAuto.setOnCheckedChangeListener((btn, on) -> {
            prefs.edit().putBoolean(KEY_AUTO_PERMISSION, on).apply();
            autoStatus.setText(on
                    ? "On · root requested at every launch"
                    : "Off · root requested manually");
            if (on && !tgRoot.isChecked()) {
                ui.postDelayed(() -> {
                    if (tgAuto.isChecked() && !tgRoot.isChecked()) tgRoot.setChecked(true);
                }, 600L);
            }
        });
        tgAuto.setChecked(prefs.getBoolean(KEY_AUTO_PERMISSION, false));

        playEntrance();
        startHeaderPulse();
    }

    /** Staggered slide-up + fade for the header and the three cards. */
    private void playEntrance() {
        float dp = getResources().getDisplayMetrics().density;
        View[] views = {header, cardKernel, cardRoot, cardAuto, footer};
        for (int i = 0; i < views.length; i++) {
            View v = views[i];
            v.setAlpha(0f);
            v.setTranslationY(40f * dp);
            v.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(60L + i * 130L)
                    .setDuration(430L)
                    .setInterpolator(new FastOutSlowInInterpolator())
                    .start();
        }
    }

    /** Shows/hides the live kernel panel and starts/stops the uptime ticker. */
    private void applyKernelDetail(boolean on) {
        prefs.edit().putBoolean(KEY_KERNEL_DETAIL, on).apply();
        kernelDetail.animate().cancel();   // drop any in-flight show/hide end action
        if (on) {
            kernelSub.setText("Live · " + KernelInfo.hardware());
            kernelDetail.setAlpha(0f);
            kernelDetail.setTranslationY(12f * getResources().getDisplayMetrics().density);
            kernelDetail.setVisibility(View.VISIBLE);
            kernelDetail.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(260L)
                    .setInterpolator(new FastOutSlowInInterpolator())
                    .start();
            startUptimeTicker();
        } else {
            kernelSub.setText("Detail off · " + KernelInfo.hardware());
            kernelDetail.animate()
                    .alpha(0f)
                    .setDuration(160L)
                    .withEndAction(() -> {
                        kernelDetail.setVisibility(View.GONE);
                        kernelDetail.setAlpha(1f);
                        kernelDetail.setTranslationY(0f);
                    })
                    .start();
            stopUptimeTicker();
        }
    }

    private void startUptimeTicker() {
        if (uptimeTick != null) return;
        uptimeTick = new Runnable() {
            @Override
            public void run() {
                long s = KernelInfo.uptimeSeconds();
                kernelUptime.setText(s >= 0 ? formatUptime(s) : "unavailable");
                ui.postDelayed(this, 1000L);
            }
        };
        uptimeTick.run();
    }

    private void stopUptimeTicker() {
        if (uptimeTick != null) {
            ui.removeCallbacks(uptimeTick);
            uptimeTick = null;
        }
    }

    /** Fires a real "su -c id" probe on a background thread. */
    private void runRootCheck() {
        final int seq = ++rootSeq;
        checking = true;
        setDotColor(DOT_CHECKING);
        startStatusPulse();
        rootStatus.setText("Checking root access…");
        rootDetail.setText("Executing su -c id …");

        RootManager.check(ROOT_TIMEOUT_MS, result -> runOnUiThread(() -> {
            if (seq != rootSeq || !tgRoot.isChecked()) return;   // stale callback
            checking = false;
            stopStatusPulse();
            applyRootResult(result);
        }));
    }

    private void applyRootResult(RootManager.Result result) {
        switch (result.status) {
            case RootManager.STATUS_GRANTED:
                setDotColor(DOT_GRANTED);
                rootStatus.setText("ROOT GRANTED");
                rootDetail.setText(result.detail);
                break;
            case RootManager.STATUS_DENIED:
                setDotColor(DOT_DENIED);
                rootStatus.setText("ROOT DENIED");
                rootDetail.setText(result.detail);
                break;
            case RootManager.STATUS_NO_SU:
                setDotColor(DOT_WARN);
                rootStatus.setText("SU NOT FOUND");
                rootDetail.setText(result.detail);
                break;
            default:
                setDotColor(DOT_WARN);
                rootStatus.setText("ROOT TIMEOUT");
                rootDetail.setText(result.detail);
                break;
        }
    }

    private void setDotColor(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        rootDot.setBackground(d);
    }

    private void startStatusPulse() {
        if (statusPulse != null) return;
        statusPulse = pulse(rootDot, 0.25f, 700L);
        statusPulse.start();
    }

    private void stopStatusPulse() {
        if (statusPulse != null) {
            statusPulse.cancel();
            statusPulse = null;
        }
        rootDot.setAlpha(1f);
    }

    private void startHeaderPulse() {
        if (headerPulse != null) return;
        headerPulse = pulse(headerDot, 0.45f, 1400L);
        headerPulse.start();
    }

    private static ValueAnimator pulse(View target, float minAlpha, long duration) {
        ValueAnimator a = ValueAnimator.ofFloat(1f, minAlpha);
        a.setDuration(duration);
        a.setRepeatCount(ValueAnimator.INFINITE);
        a.setRepeatMode(ValueAnimator.REVERSE);
        a.addUpdateListener(an -> target.setAlpha((float) an.getAnimatedValue()));
        return a;
    }

    private static String formatUptime(long totalSeconds) {
        long d = totalSeconds / 86400;
        long h = (totalSeconds % 86400) / 3600;
        long m = (totalSeconds % 3600) / 60;
        long s = totalSeconds % 60;
        if (d > 0) return String.format(Locale.US, "%dd %02dh %02dm", d, h, m);
        if (h > 0) return String.format(Locale.US, "%dh %02dm %02ds", h, m, s);
        return String.format(Locale.US, "%dm %02ds", m, s);
    }

    @Override
    protected void onStart() {
        super.onStart();
        startHeaderPulse();
        if (checking) startStatusPulse();
        if (tgKernel.isChecked() && uptimeTick == null) startUptimeTicker();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopUptimeTicker();
        stopStatusPulse();
        if (headerPulse != null) {
            headerPulse.cancel();
            headerPulse = null;
        }
    }
}
