package io.github.kesh2k.keshcar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * Clean XYAuto-inspired FM frequency tuner scale ruler (88 - 108 MHz) drawn crisply on Canvas.
 */
final class FmDialView extends View {
  private final float density;
  private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private ThemePalette pal = ThemePalette.NIGHT;
  private float freqMhz = 93.5f;

  FmDialView(Context c) {
    super(c);
    density = c.getResources().getDisplayMetrics().density;
    tickPaint.setStrokeCap(Paint.Cap.ROUND);
    needlePaint.setStrokeCap(Paint.Cap.ROUND);
  }

  void setPalette(ThemePalette p) { this.pal = p; invalidate(); }

  void setFrequency(float mhz) {
    this.freqMhz = Math.max(87.5f, Math.min(108.0f, mhz));
    invalidate();
  }

  @Override protected void onDraw(Canvas c) {
    float w = getWidth(), h = getHeight();
    if (w <= 0 || h <= 0) return;
    int ticks = 29;
    float pad = 4f * density;
    float span = w - pad * 2f;
    for (int i = 0; i < ticks; i++) {
      float x = pad + span * (i / (float) (ticks - 1));
      boolean major = (i % 4 == 0);
      float th = major ? h * 0.65f : h * 0.36f;
      tickPaint.setStrokeWidth((major ? 1.5f : 1.0f) * density);
      tickPaint.setColor(ThemePalette.withAlpha(pal.textSecondary, major ? 150 : 75));
      c.drawLine(x, h - th, x, h, tickPaint);
    }
    // Red/accent tuner indicator needle
    float frac = (freqMhz - 87.5f) / (108.0f - 87.5f);
    float nx = pad + span * frac;
    needlePaint.setStrokeWidth(2.4f * density);
    needlePaint.setColor(0xFFEF4444);
    c.drawLine(nx, 2f * density, nx, h, needlePaint);
  }
}
