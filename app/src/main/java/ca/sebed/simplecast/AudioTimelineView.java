package ca.sebed.simplecast;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Right edge is live; the blue region is history actually retained by the TV. */
public final class AudioTimelineView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int availableMs, delayMs;
    private String state = "original";
    private IntConsumer changed;
    public AudioTimelineView(Context context) { super(context); setFocusable(true); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES); }
    void onDelayChanged(IntConsumer listener) { changed = listener; }
    void setState(int available, int delay, String state) {
        availableMs = PcmDelayLine.clamp(available); delayMs = PcmDelayLine.clamp(delay); this.state = state;
        setContentDescription("Historique audio : " + seconds(availableMs) + " secondes disponibles, retard choisi " + seconds(delayMs) + " secondes"); invalidate();
    }
    private String seconds(int ms) { return String.format(Locale.CANADA_FRENCH, "%.1f", ms / 1000.0); }
    @Override protected void onMeasure(int width, int height) { setMeasuredDimension(resolveSize(dp(300), width), resolveSize(dp(94), height)); }
    private float x(int ms) { return dp(14) + (getWidth() - dp(28)) * (1f - ms / 120000f); }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas); float left = dp(14), right = getWidth() - dp(14), y = dp(40);
        paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeWidth(dp(10)); paint.setColor(0xff304254); canvas.drawLine(left, y, right, y, paint);
        paint.setColor(0xff91b6d4); if (availableMs > 0) canvas.drawLine(x(availableMs), y, right, y, paint);
        paint.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity); paint.setColor(0xffa6b4c2);
        paint.setTextAlign(Paint.Align.LEFT); canvas.drawText("−2 min", left, y + dp(32), paint);
        paint.setTextAlign(Paint.Align.CENTER); canvas.drawText("−1 min", getWidth() / 2f, y + dp(32), paint);
        paint.setTextAlign(Paint.Align.RIGHT); canvas.drawText("Direct", right, y + dp(32), paint);
        float cursor = x(delayMs); boolean waiting = availableMs < delayMs;
        paint.setColor(0xffe8eef4); paint.setStrokeWidth(dp(2)); canvas.drawLine(cursor, y - dp(10), cursor, y + dp(12), paint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(waiting ? 0xff18212b : 0xffe8eef4); canvas.drawCircle(cursor, y, dp(8), paint);
        paint.setStyle(Paint.Style.STROKE); paint.setColor(0xffe8eef4); canvas.drawCircle(cursor, y, dp(8), paint); paint.setStyle(Paint.Style.FILL);
        String label = state.equals("original") ? "Réglage" : state.equals("paused") ? "Pause" : waiting ? "En attente" : "Écoute";
        float half = paint.measureText(label) / 2; paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(label, Math.max(left + half, Math.min(right - half, cursor)), y - dp(20), paint);
    }
    private void move(float x) {
        float fraction = (x - dp(14)) / Math.max(1, getWidth() - dp(28));
        int requested = PcmDelayLine.clamp(Math.round((1 - fraction) * 1200) * 100);
        if (changed != null) changed.accept(requested);
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: if (Math.abs(event.getY() - dp(40)) > dp(24)) return false; getParent().requestDisallowInterceptTouchEvent(true); move(event.getX()); return true;
            case MotionEvent.ACTION_MOVE: move(event.getX()); return true;
            case MotionEvent.ACTION_UP: move(event.getX()); getParent().requestDisallowInterceptTouchEvent(false); performClick(); return true;
            case MotionEvent.ACTION_CANCEL: getParent().requestDisallowInterceptTouchEvent(false); return true;
            default: return super.onTouchEvent(event);
        }
    }
    @Override public boolean performClick() { super.performClick(); return true; }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info); info.setClassName("android.widget.SeekBar");
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0, 120000, 120000 - delayMs));
        if (isEnabled()) { info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS); info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD); }
    }
    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        if (!isEnabled()) return false;
        int requested;
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) requested = delayMs - 1000;
        else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) requested = delayMs + 1000;
        else if (action == android.R.id.accessibilityActionSetProgress && args != null) requested = 120000 - Math.round(args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE));
        else return super.performAccessibilityAction(action, args);
        if (changed != null) changed.accept(PcmDelayLine.clamp(requested)); return true;
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
