package nova.kernel.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.FastOutSlowInInterpolator;
import android.widget.CompoundButton;

/**
 * Custom animated switch used by every row of the NOVA KERNEL panel.
 * The thumb slides with a spring-like interpolator and the track colour
 * blends between the off/on palette as the state changes.
 */
public class NovaToggle extends CompoundButton {

    private static final int TRACK_OFF = 0xFF2A3A55;
    private static final int TRACK_ON = 0xFF22D3EE;
    private static final int THUMB = 0xFFFFFFFF;
    private static final long ANIM_MS = 220L;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final float density;
    private final float thumbPad;

    private float progress;          // 0 = off, 1 = on
    private ValueAnimator animator;
    private boolean inited;

    public NovaToggle(Context context) {
        this(context, null);
    }

    public NovaToggle(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public NovaToggle(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = context.getResources().getDisplayMetrics().density;
        thumbPad = 3.5f * density;
        trackPaint.setStyle(Paint.Style.FILL);
        thumbPaint.setStyle(Paint.Style.FILL);
        progress = isChecked() ? 1f : 0f;
        inited = true;
    }

    @Override
    public void setChecked(boolean checked) {
        super.setChecked(checked);          // may run before fields exist during inflation
        if (inited) animateTo(checked ? 1f : 0f);
    }

    private void animateTo(float target) {
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(progress, target);
        animator.setDuration(ANIM_MS);
        animator.setInterpolator(new FastOutSlowInInterpolator());
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = Math.round(52f * density);
        int h = Math.round(30f * density);
        setMeasuredDimension(
                resolveSize(w, widthMeasureSpec),
                resolveSize(h, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float alpha = isEnabled() ? 1f : 0.4f;

        trackRect.set(0f, 0f, w, h);
        trackPaint.setColor(blend(TRACK_OFF, TRACK_ON, progress));
        trackPaint.setAlpha(Math.round(Color.alpha(trackPaint.getColor()) * alpha));
        canvas.drawRoundRect(trackRect, h / 2f, h / 2f, trackPaint);

        float r = h / 2f - thumbPad;
        float cx = thumbPad + r + progress * (w - 2f * (thumbPad + r));
        thumbPaint.setColor(THUMB);
        thumbPaint.setAlpha(Math.round(255 * alpha));
        canvas.drawCircle(cx, h / 2f, r, thumbPaint);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return "Switch";
    }

    private static int blend(int from, int to, float t) {
        int a = Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t);
        int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * t);
        int g = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * t);
        int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t);
        return Color.argb(a, r, g, b);
    }
}
