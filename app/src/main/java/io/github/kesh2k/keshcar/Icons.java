package io.github.kesh2k.keshcar;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Crisp thin-outline automotive vector glyphs (exact |<  ( || )  >| style from user reference).
 */
final class Icons {
  static final int NAVI = 1, BT = 2, APPS = 3, RADIO = 4, SETTINGS = 5,
      WIFI = 6, GPS = 7, SUN = 8, MOON = 9, WEATHER = 10,
      PLAY = 11, PAUSE = 12, PREV = 13, NEXT = 14,
      NOTE = 15, HISTORY = 16, CLOSE = 17, CAR = 18, PLUS = 19, HOME = 20;

  static Drawable of(int kind, int color) {
    return new Glyph(kind, color);
  }

  static final class Glyph extends Drawable {
    private final int kind;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rf = new RectF();
    private float cachedCornerU = -1f;
    private android.graphics.CornerPathEffect cachedCornerEffect;

    Glyph(int kind, int color) {
      this.kind = kind;
      p.setColor(color);
      p.setStrokeCap(Paint.Cap.ROUND);
      p.setStrokeJoin(Paint.Join.ROUND);
    }

    void setColor(int color) {
      if (p.getColor() != color) {
        p.setColor(color);
        invalidateSelf();
      }
    }

    @Override public void draw(Canvas c) {
      Rect b = getBounds();
      float s = Math.min(b.width(), b.height());
      if (s <= 0) return;
      float cx = b.exactCenterX(), cy = b.exactCenterY();
      float u = s / 24f;
      c.save();
      c.translate(cx - 12f * u, cy - 12f * u);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(1.65f * u);

      switch (kind) {
        case NAVI: {
          path.reset();
          path.moveTo(12 * u, 3.2f * u);
          path.lineTo(19.4f * u, 20.0f * u);
          path.lineTo(12 * u, 16.4f * u);
          path.lineTo(4.6f * u, 20.0f * u);
          path.close();
          p.setStyle(Paint.Style.FILL);
          c.drawPath(path, p);
          break;
        }
        case BT: {
          path.reset();
          path.moveTo(7 * u, 7.5f * u);
          path.lineTo(17 * u, 16.5f * u);
          path.lineTo(12 * u, 21f * u);
          path.lineTo(12 * u, 3f * u);
          path.lineTo(17 * u, 7.5f * u);
          path.lineTo(7 * u, 16.5f * u);
          c.drawPath(path, p);
          break;
        }
        case APPS: {
          // Crisp thin-outline 2x2 rounded-square grid matching Settings/Radio stroke weight
          float r = 2.1f * u;
          rf.set(4.5f * u, 4.5f * u, 10.6f * u, 10.6f * u);
          c.drawRoundRect(rf, r, r, p);
          rf.set(13.4f * u, 4.5f * u, 19.5f * u, 10.6f * u);
          c.drawRoundRect(rf, r, r, p);
          rf.set(4.5f * u, 13.4f * u, 10.6f * u, 19.5f * u);
          c.drawRoundRect(rf, r, r, p);
          rf.set(13.4f * u, 13.4f * u, 19.5f * u, 19.5f * u);
          c.drawRoundRect(rf, r, r, p);
          break;
        }
        case RADIO: {
          c.drawLine(6 * u, 8.5f * u, 16.5f * u, 4 * u, p);
          rf.set(3.5f * u, 8.5f * u, 20.5f * u, 19.8f * u);
          c.drawRoundRect(rf, 2.8f * u, 2.8f * u, p);
          c.drawCircle(8.5f * u, 14.5f * u, 2.2f * u, p);
          c.drawLine(13.5f * u, 12.6f * u, 17.5f * u, 12.6f * u, p);
          c.drawLine(13.5f * u, 16.2f * u, 17.5f * u, 16.2f * u, p);
          break;
        }
        case SETTINGS: {
          // Clean minimalist XYAuto-style rounded hexagon nut + center circle
          p.setStrokeWidth(1.9f * u);
          if (cachedCornerEffect == null || cachedCornerU != u) {
            cachedCornerU = u;
            cachedCornerEffect = new android.graphics.CornerPathEffect(2.0f * u);
          }
          p.setPathEffect(cachedCornerEffect);
          path.reset();
          float rHex = 8.6f;
          for (int i = 0; i < 6; i++) {
            double a = Math.toRadians(i * 60.0 - 90.0);
            float px = (float) (12.0 + rHex * Math.cos(a)) * u;
            float py = (float) (12.0 + rHex * Math.sin(a)) * u;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
          }
          path.close();
          c.drawPath(path, p);
          p.setPathEffect(null);
          c.drawCircle(12 * u, 12 * u, 3.5f * u, p);
          break;
        }
        case WIFI: {
          p.setStrokeWidth(1.85f * u);
          float wy = 18.4f * u;
          float cxw = 12f * u;
          rf.set(cxw - 10.2f * u, wy - 10.2f * u, cxw + 10.2f * u, wy + 10.2f * u);
          c.drawArc(rf, 224f, 92f, false, p);
          rf.set(cxw - 6.7f * u, wy - 6.7f * u, cxw + 6.7f * u, wy + 6.7f * u);
          c.drawArc(rf, 224f, 92f, false, p);
          rf.set(cxw - 3.4f * u, wy - 3.4f * u, cxw + 3.4f * u, wy + 3.4f * u);
          c.drawArc(rf, 224f, 92f, false, p);
          p.setStyle(Paint.Style.FILL);
          c.drawCircle(cxw, wy, 1.35f * u, p);
          break;
        }
        case GPS: {
          // Clean thin-outline location map pin
          path.reset();
          path.moveTo(12f * u, 20.8f * u);
          path.cubicTo(7.2f * u, 15.6f * u, 5.2f * u, 12.2f * u, 5.2f * u, 9.4f * u);
          rf.set(5.2f * u, 2.6f * u, 18.8f * u, 16.2f * u);
          path.arcTo(rf, 180f, 180f, false);
          path.cubicTo(18.8f * u, 12.2f * u, 16.8f * u, 15.6f * u, 12f * u, 20.8f * u);
          path.close();
          c.drawPath(path, p);
          c.drawCircle(12f * u, 9.4f * u, 2.4f * u, p);
          break;
        }
        case SUN: {
          c.drawCircle(12 * u, 12 * u, 4.0f * u, p);
          for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4.0;
            c.drawLine((float) (12 + 6.6 * Math.cos(a)) * u, (float) (12 + 6.6 * Math.sin(a)) * u,
                (float) (12 + 9.0 * Math.cos(a)) * u, (float) (12 + 9.0 * Math.sin(a)) * u, p);
          }
          break;
        }
        case MOON: {
          path.reset();
          path.moveTo(15.6f * u, 4.4f * u);
          rf.set(4.5f * u, 4.5f * u, 19.5f * u, 19.5f * u);
          path.arcTo(rf, -58f, 232f, false);
          path.quadTo(11.2f * u, 12.8f * u, 15.6f * u, 4.4f * u);
          path.close();
          c.drawPath(path, p);
          break;
        }
        case WEATHER: {
          rf.set(5 * u, 10 * u, 19 * u, 18 * u);
          c.drawRoundRect(rf, 4 * u, 4 * u, p);
          c.drawCircle(10 * u, 9.5f * u, 3.2f * u, p);
          break;
        }
        case PLAY: {
          p.setStyle(Paint.Style.FILL);
          path.reset();
          path.moveTo(8.4f * u, 5.4f * u);
          path.lineTo(18.6f * u, 12f * u);
          path.lineTo(8.4f * u, 18.6f * u);
          path.close();
          c.drawPath(path, p);
          break;
        }
        case PAUSE: {
          p.setStyle(Paint.Style.FILL);
          rf.set(7.2f * u, 5.4f * u, 10.4f * u, 18.6f * u);
          c.drawRoundRect(rf, 1.5f * u, 1.5f * u, p);
          rf.set(13.6f * u, 5.4f * u, 16.8f * u, 18.6f * u);
          c.drawRoundRect(rf, 1.5f * u, 1.5f * u, p);
          break;
        }
        case PREV: {
          p.setStyle(Paint.Style.FILL);
          rf.set(5.6f * u, 6.2f * u, 7.8f * u, 17.8f * u);
          c.drawRoundRect(rf, 1.1f * u, 1.1f * u, p);
          path.reset();
          path.moveTo(18.0f * u, 6.2f * u);
          path.lineTo(8.8f * u, 12f * u);
          path.lineTo(18.0f * u, 17.8f * u);
          path.close();
          c.drawPath(path, p);
          break;
        }
        case NEXT: {
          p.setStyle(Paint.Style.FILL);
          rf.set(16.2f * u, 6.2f * u, 18.4f * u, 17.8f * u);
          c.drawRoundRect(rf, 1.1f * u, 1.1f * u, p);
          path.reset();
          path.moveTo(6.0f * u, 6.2f * u);
          path.lineTo(15.2f * u, 12f * u);
          path.lineTo(6.0f * u, 17.8f * u);
          path.close();
          c.drawPath(path, p);
          break;
        }
        case NOTE: {
          c.drawLine(10 * u, 16.5f * u, 10 * u, 6.2f * u, p);
          c.drawLine(17 * u, 14.8f * u, 17 * u, 5 * u, p);
          c.drawLine(10 * u, 6.2f * u, 17 * u, 5 * u, p);
          p.setStyle(Paint.Style.FILL);
          c.drawCircle(7.8f * u, 16.8f * u, 2.5f * u, p);
          c.drawCircle(14.8f * u, 15.2f * u, 2.5f * u, p);
          break;
        }
        case HISTORY: {
          rf.set(4.6f * u, 4.6f * u, 19.4f * u, 19.4f * u);
          c.drawArc(rf, -145f, 290f, false, p);
          path.reset();
          path.moveTo(4.2f * u, 4.8f * u);
          path.lineTo(4.6f * u, 8.6f * u);
          path.lineTo(8.4f * u, 8.0f * u);
          c.drawPath(path, p);
          c.drawLine(12 * u, 8.2f * u, 12 * u, 12.2f * u, p);
          c.drawLine(12 * u, 12.2f * u, 15.2f * u, 14.0f * u, p);
          break;
        }
        case CLOSE: {
          c.drawLine(6.5f * u, 6.5f * u, 17.5f * u, 17.5f * u, p);
          c.drawLine(17.5f * u, 6.5f * u, 6.5f * u, 17.5f * u, p);
          break;
        }
        case CAR: {
          path.reset();
          path.moveTo(4.5f * u, 14.5f * u);
          path.lineTo(6.5f * u, 9.2f * u);
          path.lineTo(17.5f * u, 9.2f * u);
          path.lineTo(19.5f * u, 14.5f * u);
          path.close();
          c.drawPath(path, p);
          c.drawCircle(7.5f * u, 16.5f * u, 1.8f * u, p);
          c.drawCircle(16.5f * u, 16.5f * u, 1.8f * u, p);
          break;
        }
        case PLUS: {
          c.drawLine(12 * u, 6 * u, 12 * u, 18 * u, p);
          c.drawLine(6 * u, 12 * u, 18 * u, 12 * u, p);
          break;
        }
        case HOME: {
          path.reset();
          path.moveTo(4 * u, 11.5f * u);
          path.lineTo(12 * u, 4.5f * u);
          path.lineTo(20 * u, 11.5f * u);
          c.drawPath(path, p);
          c.drawLine(6.5f * u, 10.5f * u, 6.5f * u, 19 * u, p);
          c.drawLine(17.5f * u, 10.5f * u, 17.5f * u, 19 * u, p);
          c.drawLine(6.5f * u, 19 * u, 17.5f * u, 19 * u, p);
          break;
        }
      }
      c.restore();
    }

    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
  }
}
