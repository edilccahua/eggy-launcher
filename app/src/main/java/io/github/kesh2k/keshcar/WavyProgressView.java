package io.github.kesh2k.keshcar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Clean seekable media progress slider (0 CPU in idle, no continuous frame ticker).
 * Supports touch/drag seeking with a subtle touch halo while scrubbing.
 */
final class WavyProgressView extends View {
  interface OnSeekListener {
    void onScrub(float frac);
    void onSeekCommit(float frac);
  }

  private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final float density;

  private float fraction = 0f;
  private boolean playing = false;
  private boolean scrubbing = false;
  private OnSeekListener seekListener;

  WavyProgressView(Context c) {
    super(c);
    density = c.getResources().getDisplayMetrics().density;
    activePaint.setStyle(Paint.Style.STROKE);
    activePaint.setStrokeCap(Paint.Cap.ROUND);
    activePaint.setStrokeWidth(4.2f * density);

    trackPaint.setStyle(Paint.Style.STROKE);
    trackPaint.setStrokeCap(Paint.Cap.ROUND);
    trackPaint.setStrokeWidth(3.5f * density);

    thumbPaint.setStyle(Paint.Style.FILL);
    haloPaint.setStyle(Paint.Style.FILL);
  }

  void setOnSeekListener(OnSeekListener l) {
    this.seekListener = l;
  }

  void setColors(int activeColor, int trackColor) {
    activePaint.setColor(activeColor);
    thumbPaint.setColor(activeColor);
    haloPaint.setColor(ThemePalette.withAlpha(activeColor, 55));
    trackPaint.setColor(trackColor);
    invalidate();
  }

  void setState(float progress01, boolean isPlaying) {
    float next = Math.max(0f, Math.min(1f, progress01));
    boolean changedPlay = (playing != isPlaying);
    playing = isPlaying;
    if (!scrubbing) {
      if (Math.abs(next - fraction) <= 0.0005f && !changedPlay) return;
      fraction = next;
    } else if (!changedPlay) {
      return;
    }
    invalidate();
  }

  @Override public boolean onTouchEvent(MotionEvent e) {
    float w = getWidth();
    float pad = 8f * density;
    float usable = w - 2f * pad;
    if (usable <= 0f) return false;
    float frac = Math.max(0f, Math.min(1f, (e.getX() - pad) / usable));

    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        scrubbing = true;
        fraction = frac;
        if (seekListener != null) seekListener.onScrub(frac);
        invalidate();
        return true;
      case MotionEvent.ACTION_MOVE:
        scrubbing = true;
        fraction = frac;
        if (seekListener != null) seekListener.onScrub(frac);
        invalidate();
        return true;
      case MotionEvent.ACTION_UP:
        scrubbing = false;
        fraction = frac;
        if (seekListener != null) seekListener.onSeekCommit(frac);
        invalidate();
        return true;
      case MotionEvent.ACTION_CANCEL:
        scrubbing = false;
        invalidate();
        return true;
    }
    return super.onTouchEvent(e);
  }

  @Override protected void onDraw(Canvas c) {
    float w = getWidth(), h = getHeight();
    if (w <= 0 || h <= 0) return;
    float cy = h * 0.5f;
    float pad = 8f * density;
    float startX = pad;
    float endX = w - pad;
    if (endX <= startX) return;
    float curX = startX + (endX - startX) * fraction;

    c.drawLine(startX, cy, endX, cy, trackPaint);
    if (curX > startX) {
      c.drawLine(startX, cy, curX, cy, activePaint);
    }

    float r = (scrubbing ? 8.5f : 5.5f) * density;
    if (scrubbing) {
      c.drawCircle(curX, cy, 14f * density, haloPaint);
    }
    c.drawCircle(curX, cy, r, thumbPaint);
  }
}
