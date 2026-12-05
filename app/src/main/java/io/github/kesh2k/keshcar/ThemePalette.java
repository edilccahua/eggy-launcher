package io.github.kesh2k.keshcar;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;

/**
 * Dual-mode Automotive Theme (Always high-contrast white icons):
 * - NIGHT (default): Silver-gray horizon on black.
 * - DAY: Muted rose over deep automotive blue.
 */
final class ThemePalette {
  final boolean night;
  final int bg;             // Solid fallback / status bar
  final int bgTop;          // Background gradient top
  final int bgMid;          // Background gradient mid
  final int bgBot;          // Background gradient bottom
  final int railBg;         // Left menu rail
  final int panelBg;        // Unified translucent right panel
  final int surfaceElevated;
  final int hairline;
  final int textPrimary;
  final int textSecondary;
  final int textMuted;
  final int accent;
  final int accentSoft;
  final int onAccent;
  final int ok;
  final int warn;
  final int roadLine;
  final int windColor;

  static Typeface fontDisplay; // Michroma (wide CarWebGuru style)
  static Typeface fontBold;    // Chakra Petch Bold
  static Typeface fontMedium;  // Chakra Petch Medium
  static Typeface fontMono;    // SpaceMono (OpenLauncher settings/telemetry)

  static void initFonts(Context ctx) {
    if (fontDisplay != null) return;
    try { fontDisplay = Typeface.createFromAsset(ctx.getAssets(), "fonts/michroma.ttf"); } catch (Exception e) { fontDisplay = Typeface.DEFAULT_BOLD; }
    try { fontBold = Typeface.createFromAsset(ctx.getAssets(), "fonts/chakra_bold.ttf"); } catch (Exception e) { fontBold = Typeface.DEFAULT_BOLD; }
    try { fontMedium = Typeface.createFromAsset(ctx.getAssets(), "fonts/chakra_medium.ttf"); } catch (Exception e) { fontMedium = Typeface.DEFAULT; }
    try { fontMono = Typeface.createFromAsset(ctx.getAssets(), "fonts/mono_regular.ttf"); } catch (Exception e) { fontMono = Typeface.MONOSPACE; }
  }

  private ThemePalette(boolean night, int bg, int bgTop, int bgMid, int bgBot, int railBg,
      int panelBg, int surfaceElevated, int hairline, int textPrimary, int textSecondary,
      int textMuted, int accent, int accentSoft, int onAccent, int ok, int warn,
      int roadLine, int windColor) {
    this.night = night;
    this.bg = bg;
    this.bgTop = bgTop;
    this.bgMid = bgMid;
    this.bgBot = bgBot;
    this.railBg = railBg;
    this.panelBg = panelBg;
    this.surfaceElevated = surfaceElevated;
    this.hairline = hairline;
    this.textPrimary = textPrimary;
    this.textSecondary = textSecondary;
    this.textMuted = textMuted;
    this.accent = accent;
    this.accentSoft = accentSoft;
    this.onAccent = onAccent;
    this.ok = ok;
    this.warn = warn;
    this.roadLine = roadLine;
    this.windColor = windColor;
  }

  static final ThemePalette NIGHT = new ThemePalette(
      true,
      0xFF000000,
      0xFF08080A, 0xFF35363B, 0xFF000000,
      0xCC060608,
      0xE6141519,
      0xFF1A1B20,
      0xFF23252C,
      0xFFFFFFFF,
      0xFFB0B4BE,
      0xFF727782,
      0xFFFFFFFF,
      0x22FFFFFF,
      0xFF000000,
      0xFF22C55E,
      0xFFF59E0B,
      0xFF52525B,
      0xFFD4D4D8
  );

  static final ThemePalette DAY_BLUE = new ThemePalette(
      false,
      0xFF071630,
      0xFF693754, 0xFF102952, 0xFF040E21,
      0xB0051128,
      0xCC0D234A,
      0xCC122852,
      0x40FFFFFF,
      0xFFFFFFFF,
      0xFFC9D8F0,
      0xFF8AA2C7,
      0xFF60A5FA,
      0x28FFFFFF,
      0xFF051126,
      0xFF34D399,
      0xFFFBBF24,
      0xFF7BA4E8,
      0xFFB8D4FF
  );

  static ThemePalette of(boolean night) { return night ? NIGHT : DAY_BLUE; }

  Drawable rootBackground() {
    GradientDrawable.Orientation direction = night
        ? GradientDrawable.Orientation.TOP_BOTTOM : GradientDrawable.Orientation.TR_BL;
    return new GradientDrawable(direction, new int[]{bgTop, bgMid, bgBot});
  }

  GradientDrawable unifiedPanel(float radiusPx) {
    GradientDrawable g = new GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        night ? new int[]{0xE6141519, 0xF00B0C10} : new int[]{0xCC0D234A, 0xE007152E}
    );
    g.setCornerRadius(radiusPx);
    g.setStroke(1, hairline);
    return g;
  }

  GradientDrawable flatCard(float radiusPx, int bgCol) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(bgCol);
    g.setCornerRadius(radiusPx);
    return g;
  }

  StateListDrawable pressable(int baseColor, int strokeColor, float radiusPx, int strokePx) {
    GradientDrawable normal = new GradientDrawable();
    normal.setColor(baseColor);
    normal.setCornerRadius(radiusPx);
    if (strokePx > 0) normal.setStroke(strokePx, strokeColor);

    GradientDrawable pressed = new GradientDrawable();
    pressed.setColor(0x28FFFFFF);
    pressed.setCornerRadius(radiusPx);
    if (strokePx > 0) pressed.setStroke(strokePx, textPrimary);

    StateListDrawable s = new StateListDrawable();
    s.addState(new int[]{android.R.attr.state_pressed}, pressed);
    s.addState(new int[]{}, normal);
    return s;
  }

  static int extractSeed(Bitmap art, int fallback) {
    if (art == null || art.isRecycled()) return fallback;
    try {
      Bitmap s = Bitmap.createScaledBitmap(art, 16, 16, true);
      float bestScore = -1f;
      int bestColor = fallback;
      float[] hsv = new float[3];
      for (int y = 0; y < 16; y++) {
        for (int x = 0; x < 16; x++) {
          int c = s.getPixel(x, y);
          Color.colorToHSV(c, hsv);
          if (hsv[2] < 0.2f) continue;
          float score = hsv[1] * 1.5f + (1f - Math.abs(hsv[2] - 0.55f));
          if (score > bestScore) { bestScore = score; bestColor = c; }
        }
      }
      if (s != art) s.recycle();
      return bestColor;
    } catch (Exception e) { return fallback; }
  }

  int tintedAccent(int seed) {
    float[] hsv = new float[3];
    Color.colorToHSV(seed, hsv);
    hsv[1] = Math.max(0.30f, Math.min(0.68f, hsv[1]));
    hsv[2] = Math.max(0.78f, Math.min(0.96f, hsv[2]));
    return Color.HSVToColor(hsv);
  }

  static int withAlpha(int color, int alpha) {
    return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
  }
}
