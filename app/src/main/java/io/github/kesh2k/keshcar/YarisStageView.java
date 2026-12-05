package io.github.kesh2k.keshcar;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.widget.FrameLayout;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Draws the native speedometer and the two camera states of the Yaris. */
final class YarisStageView extends FrameLayout {
  // The endpoint images and each pre-rendered frame share this logical canvas and contact line.
  private static final int ART_WIDTH = 576;
  private static final int ART_HEIGHT = 384;
  private static final int ART_GROUND = 333;
  // The illustrated mirror view is registered at the front (276, 330)
  // and rear (474, 260) tire contacts in artwork coordinates.
  private static final int PARKED_BODY_TOP = 67;
  private static final int REFLECTION_LEFT = 58;
  private static final int REFLECTION_TOP = 258;
  private static final int REFLECTION_RIGHT = 515;
  private static final int REFLECTION_BOTTOM = 490;
  private static final float PARKED_ENLARGEMENT = 1.15f;
  private static final float DRIVING_ENLARGEMENT = 1.14f;
  private static final int ATLAS_COLUMNS = 7;
  private static final int ATLAS_FRAMES = 35;
  // The pre-rendered cells omit only transparent margins of the 320 × 214 export.
  private static final int FRAME_WIDTH = 320;
  private static final int FRAME_HEIGHT = 214;
  private static final int FRAME_LEFT = 23;
  private static final int CELL_WIDTH = 278;
  private static final int CELL_HEIGHT = 192;
  private static final long FRAME_INTERVAL_NS = 30_500_000L;
  private static final long MEMORY_PRESSURE_COOLDOWN_MS = 60_000L;
  private static final float ROAD_HORIZON = .44f;
  private static final float ARC_START = 186f;
  private static final float ARC_SWEEP = 168f;
  private static final float[] TICK_X = new float[21];
  private static final float[] TICK_Y = new float[21];
  private static final float[] POSE_MIDPOINTS = new float[ATLAS_FRAMES + 1];
  private static final Matrix PARKED_BEAM_TAPER = new Matrix();
  private static final float[] PLATE_UNIT_QUAD = {0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f};
  private static final Matrix PLATE_LIGHT_SPREAD = new Matrix();
  private static final Path DISTANT_HILLS = createDistantHills();
  private static final Path ROADSIDE_BUILDINGS = createRoadsideBuildings();
  private static final int BASE_WIND_LINES = 4;
  private static final float[] WIND_SIDE = {-.90f, -.74f, .74f, .90f, -.82f, .82f};
  private static final float[] WIND_HEIGHT = {.64f, .78f, .64f, .78f, .87f, .87f};
  private static final ExecutorService ATLAS_EXEC = Executors.newSingleThreadExecutor();

  static {
    PARKED_BEAM_TAPER.setPolyToPoly(
        new float[]{0f, -1f, 1f, -1f, 1f, 1f, 0f, 1f}, 0,
        new float[]{0f, -.46f, 1f, -1f, 1f, 1f, 0f, .46f}, 0, 4);
    PLATE_LIGHT_SPREAD.setPolyToPoly(PLATE_UNIT_QUAD, 0,
        new float[]{.24f, 0f, .76f, 0f, .98f, .83f, .02f, .83f}, 0, 4);
    for (int i = 0; i < TICK_X.length; i++) {
      double angle = Math.toRadians(ARC_START + ARC_SWEEP * i / 20f);
      TICK_X[i] = (float) Math.cos(angle);
      TICK_Y[i] = (float) Math.sin(angle);
    }
    for (int i = 0; i < POSE_MIDPOINTS.length; i++) {
      float previous = smooth(i / (float) (ATLAS_FRAMES + 1));
      float following = smooth((i + 1f) / (ATLAS_FRAMES + 1));
      POSE_MIDPOINTS[i] = (previous + following) * .5f;
    }
  }

  // Light positions at the source poses used to render the turn atlas.
  private static final float[] FRONT_LAMP_POSES = {0f, .122f, .247f, .365f, .49f, .61f};
  private static final float[][] FRONT_LAMPS = {
      {76f, 188f, 214f, 215f}, {65f, 197f, 162f, 223f}, {58f, 230f, 94f, 228f},
      {61f, 227f, 86f, 224f}, {67f, 196f, 80f, 185f}, {57f, 163f, 70f, 156f}
  };
  private static final float[] REFLECTED_HEADLIGHTS = {81f, 395f, 222f, 424f};
  private static final float[] REAR_LAMP_POSES = {.365f, .49f, .61f, .724f, .895f, 1f};
  private static final float[][] REAR_LAMPS = {
      {488f, 219f, 495f, 211f}, {436f, 229f, 508f, 191f}, {407f, 227f, 508f, 183f},
      {363f, 234f, 501f, 184f}, {218f, 214f, 420f, 204f}, {184f, 219f, 396f, 219f}
  };
  // Plate corners at the matching rear poses in the atlas and driving artwork.
  private static final float[][] PLATE_CORNERS = {
      {503f, 203f, 508f, 200f, 508f, 215f, 504f, 216f},
      {471f, 218f, 496f, 203f, 494f, 220f, 475f, 232f},
      {446f, 213f, 493f, 198f, 488f, 220f, 450f, 236f},
      {417f, 224f, 473f, 204f, 468f, 224f, 422f, 244f},
      {275f, 221f, 359f, 216f, 355f, 246f, 281f, 250f},
      {246f, 219f, 330f, 219f, 326f, 249f, 250f, 249f}
  };
  private final float density;
  private final YarisMotion motion = new YarisMotion();
  private final Handler main = new Handler(Looper.getMainLooper());
  private final Choreographer choreographer = Choreographer.getInstance();
  private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final Paint mirrorPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final Paint artPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint windPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint arcBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint arcBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint numPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint unitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF arcRect = new RectF();
  private final RectF artDst = new RectF();
  private final RectF tileDst = new RectF();
  private final RectF mirrorDst = new RectF();
  private final Rect atlasSrc = new Rect();
  private final Matrix plateProjection = new Matrix();
  private final float[] plateCorners = new float[PLATE_UNIT_QUAD.length];
  private final Path road = new Path();
  private final Path dash = new Path();
  private final Path nearMarker = new Path();
  private final Path farMarker = new Path();
  private final View backgroundLayer;
  private final View dashLayer;
  private final View vehicleLayer;
  private final View windLayer;
  private final View gaugeLayer;

  private final Shader nightShowroom = glow(0x68252A31, 0x20182029);
  private final Shader dayShowroom = glow(0x50607995, 0x1E2E3E54);
  private final Shader dayRose = glow(0x82AE5376, 0x45A24A70);
  private final Shader shadow = glow(0xDE000000, 0x72000000);
  private final Shader floorLight = glow(0x75FFEDCC, 0x37FFD38A);
  private final Shader nightHills = new LinearGradient(0f, 0f, 0f, .50f,
      0x7B16161B, 0x0016161B, Shader.TileMode.CLAMP);
  private final Shader dayHills = new LinearGradient(0f, 0f, 0f, .50f,
      0x7B0A172B, 0x000A172B, Shader.TileMode.CLAMP);
  private final Shader roadLight = glow(0xB7FFEDC7, 0x45FFDB94);
  private final Shader headlight = glow(0xF8FFF3DB, 0x66FFE3AB);
  private final Shader taillight = glow(0xEBFD3537, 0x5CCF2929);
  private final Shader plateLamp = new RadialGradient(0, 0, 1f,
      new int[]{0xFFFFF9E8, 0xF6FFF3D0, 0x84FFD58A, 0x00FFD58A},
      new float[]{0f, .31f, .66f, 1f}, Shader.TileMode.CLAMP);
  private final Shader plateLight = glow(0xDCFFF1CF, 0x63FFE7AD);
  private final Shader amberGlow = glow(0x53FFA43C, 0x1BEE7714);
  private final ColorMatrixColorFilter nightTint = new ColorMatrixColorFilter(new float[]{
      .86f, 0, 0, 0, 0, 0, .86f, 0, 0, 0, 0, 0, .86f, 0, 0, 0, 0, 0, 1f, 0
  });
  private Shader roadGradient;
  private Shader edgeGradient;
  private Shader arcSweepShader;
  private final Matrix arcShaderMatrix = new Matrix();
  private float lastArcCx = -1f, lastArcCy = -1f;
  private int lastArcLimit = -1;
  private boolean lastArcMph = false;

  private Bitmap parkedBmp;
  private Bitmap parkedMirror;
  private Bitmap drivingBmp;
  private Bitmap turnAtlas;
  private volatile int turnRequest;
  private boolean turnRequested;
  private boolean turnLoading;
  private long turnBlockedUntil;
  private boolean customParked;
  private ThemePalette palette = ThemePalette.NIGHT;
  private int maxSpeedLimit = 150;
  private boolean mph;
  private int footerHeight;
  private float sceneWidth;
  private float sceneHeight;
  private float carCenter;
  private float carGround;
  private float carScale;
  private float gaugeHeight;
  private boolean active;
  private boolean running;
  private boolean framePending;
  private long lastVsyncNanos;
  private long alarmAt = YarisMotion.NO_DEADLINE;
  private int shownSpeed = -1;
  private String speedText = "0";
  private final Runnable alarm = () -> {
    alarmAt = YarisMotion.NO_DEADLINE;
    updateScene();
  };
  private final Choreographer.FrameCallback frame = frameTimeNanos -> {
    framePending = false;
    lastVsyncNanos = frameTimeNanos;
    updateScene();
  };

  YarisStageView(Context context) {
    super(context);
    density = context.getResources().getDisplayMetrics().density;
    arcBgPaint.setStyle(Paint.Style.STROKE);
    arcBgPaint.setStrokeCap(Paint.Cap.ROUND);
    arcBarPaint.setStyle(Paint.Style.STROKE);
    arcBarPaint.setStrokeCap(Paint.Cap.ROUND);
    tickPaint.setStrokeWidth(1.2f * density);
    windPaint.setStrokeCap(Paint.Cap.ROUND);
    numPaint.setTextAlign(Paint.Align.CENTER);
    unitPaint.setTextAlign(Paint.Align.CENTER);
    numPaint.setTypeface(ThemePalette.fontDisplay);
    unitPaint.setTypeface(ThemePalette.fontMono);
    nearMarker.moveTo(211.6f, 231.5f);
    nearMarker.quadTo(213f, 228f, 225f, 226f);
    nearMarker.quadTo(242.5f, 221.6f, 250.2f, 218.9f);
    nearMarker.lineTo(243.3f, 227f);
    nearMarker.quadTo(227.9f, 233f, 211.6f, 234.1f);
    nearMarker.close();
    farMarker.moveTo(68.5f, 199f);
    farMarker.quadTo(71f, 198f, 72f, 201.8f);
    farMarker.quadTo(72.3f, 205f, 70.7f, 208.4f);
    farMarker.lineTo(68.5f, 206f);
    farMarker.quadTo(67.3f, 203f, 68.5f, 199f);
    farMarker.close();

    // Each child gets its own hardware display list. The draw order keeps the
    // stripes behind the Yaris and the wind in front without offscreen bitmaps.
    backgroundLayer = addDrawingLayer(this::drawBackground, false);
    dashLayer = addDrawingLayer(c -> drawRoadDashes(c, sceneWidth, sceneHeight, motion.progress()), false);
    vehicleLayer = addDrawingLayer(this::drawVehicle, true);
    windLayer = addDrawingLayer(this::drawPerspectiveWind, true);
    gaugeLayer = addDrawingLayer(c -> drawMinimalistSpeedArc(c, sceneWidth, gaugeHeight), true);
  }

  private View addDrawingLayer(Consumer<Canvas> draw, boolean clipToScene) {
    View layer = new View(getContext()) {
      @Override protected void onDraw(Canvas c) {
        if (sceneWidth <= 0f || sceneHeight <= 0f) return;
        if (clipToScene) {
          c.save();
          c.clipRect(0, 0, sceneWidth, sceneHeight);
        }
        draw.accept(c);
        if (clipToScene) c.restore();
      }
    };
    layer.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    addView(layer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    return layer;
  }

  void setBitmaps(Bitmap parked, Bitmap reflection, Bitmap driving, boolean custom) {
    parkedBmp = parked;
    parkedMirror = reflection;
    drivingBmp = driving;
    boolean recalculate = customParked != custom;
    customParked = custom;
    if (recalculate) updateCamera();
    else vehicleLayer.invalidate();
    updateTurnAtlas(SystemClock.uptimeMillis());
  }

  void onMemoryPressure() {
    turnBlockedUntil = SystemClock.uptimeMillis() + MEMORY_PRESSURE_COOLDOWN_MS;
    clearTurnAtlas();
    if (motion.isInTransition()) {
      motion.finishTransition();
      updateCamera();
    }
  }

  private boolean canUseTurnAtlas(long now) {
    return running && now >= turnBlockedUntil && !customParked && parkedBmp != null && drivingBmp != null;
  }

  private void updateTurnAtlas(long now) {
    if (!canUseTurnAtlas(now) || (!motion.isConfirmingTransition() && !motion.isInTransition())) {
      clearTurnAtlas();
      return;
    }
    if (turnRequested || turnLoading || !motion.isConfirmingTransition()) return;
    turnRequested = true;
    turnLoading = true;
    final int request = ++turnRequest;
    final ActivityManager manager = getContext().getSystemService(ActivityManager.class);
    ATLAS_EXEC.execute(() -> {
      Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
      boolean memoryPressure = false;
      Bitmap decoded = null;
      try {
        if (request == turnRequest) {
          ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
          if (manager != null) manager.getMemoryInfo(memory);
          memoryPressure = memory.lowMemory;
          if (!memoryPressure && request == turnRequest) {
            decoded = BitmapFactory.decodeResource(getResources(), R.drawable.yaris_turn);
          }
        }
      } catch (OutOfMemoryError ignored) {
        memoryPressure = true;
      }
      Bitmap result = decoded;
      boolean skipForMemory = memoryPressure;
      main.post(() -> {
        turnLoading = false;
        long completedAt = SystemClock.uptimeMillis();
        if (skipForMemory && request == turnRequest) onMemoryPressure();
        if (result != null) {
          if (request == turnRequest && canUseTurnAtlas(completedAt) && motion.isConfirmingTransition()) {
            turnAtlas = result;
            result.prepareToDraw();
          } else {
            result.recycle();
          }
        }
        updateTurnAtlas(completedAt);
      });
    });
  }

  private void clearTurnAtlas() {
    if (!turnRequested) return;
    turnRequested = false;
    turnRequest++;
    if (turnAtlas != null) {
      // The render thread may still hold the previous display list.
      turnAtlas = null;
      vehicleLayer.invalidate();
    }
  }

  static Bitmap makeCustomMirror(Bitmap source) {
    int contact = source.getHeight();
    int mirrorHeight = Math.max(1, Math.round(contact * .63f));
    Bitmap mirror = Bitmap.createBitmap(source.getWidth(), mirrorHeight, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(mirror);
    c.save();
    c.translate(0, contact);
    c.scale(1, -1);
    c.drawBitmap(source, 0, 0, null);
    c.restore();
    Paint mask = new Paint();
    mask.setShader(new LinearGradient(0, 0, 0, mirrorHeight,
        new int[]{0xACFFFFFF, 0x62FFFFFF, 0x00FFFFFF}, new float[]{0, .36f, 1}, Shader.TileMode.CLAMP));
    mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    c.drawRect(0, 0, mirror.getWidth(), mirrorHeight, mask);
    return mirror;
  }

  void setPalette(ThemePalette palette) {
    this.palette = palette;
    bitmapPaint.setColorFilter(palette.night ? nightTint : null);
    mirrorPaint.setColorFilter(palette.night ? nightTint : null);
    prepareRoad();
    invalidateLayers();
  }

  void setGaugeConfig(int maxLimit, boolean isMph) {
    maxSpeedLimit = Math.max(100, maxLimit);
    mph = isMph;
    gaugeLayer.invalidate();
  }

  void setFooterHeight(int height) {
    if (footerHeight == height) return;
    footerHeight = height;
    updateDimensions();
  }

  void setDemoSpeedKmh(float kmh) {
    motion.setDemoSpeedKmh(kmh, SystemClock.uptimeMillis());
    if (running) scheduleMotion();
  }

  void setGpsSpeedKmh(float displayKmh, float gpsKmh, long ageMs) {
    float progress = motion.progress();
    motion.setGpsSpeedKmh(displayKmh, gpsKmh, ageMs, SystemClock.uptimeMillis(), running);
    if (progress != motion.progress()) updateCamera();
    if (running) scheduleMotion();
  }

  boolean isDriving() { return motion.isDriving(); }

  void restoreMotion(float kmh, boolean driving) {
    motion.restore(kmh, driving);
    updateCamera();
  }

  void setActive(boolean active) {
    this.active = active;
    updateRunningState();
  }

  @Override protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    updateRunningState();
  }

  @Override protected void onDetachedFromWindow() {
    stopMotion();
    super.onDetachedFromWindow();
  }

  @Override protected void onWindowVisibilityChanged(int visibility) {
    super.onWindowVisibilityChanged(visibility);
    updateRunningState();
  }

  private void updateRunningState() {
    boolean visible = active && isAttachedToWindow() && getWindowVisibility() == VISIBLE;
    if (visible == running) return;
    if (visible) {
      running = true;
      motion.resume(SystemClock.uptimeMillis());
      updateScene();
    } else {
      stopMotion();
    }
  }

  private void stopMotion() {
    running = false;
    choreographer.removeFrameCallback(frame);
    framePending = false;
    lastVsyncNanos = 0;
    removeCallbacks(alarm);
    alarmAt = YarisMotion.NO_DEADLINE;
    float progress = motion.progress();
    motion.suspend();
    clearTurnAtlas();
    if (progress != motion.progress()) updateCamera();
  }

  private void updateScene() {
    if (!running) return;
    float progress = motion.progress();
    float roadPhase = motion.roadPhase();
    float windPhase = motion.windPhase();
    float speed = motion.gaugeKmh();
    boolean settledParked = motion.isSettledParked();
    long now = SystemClock.uptimeMillis();
    motion.advance(now, now >= turnBlockedUntil && (turnAtlas != null || customParked));
    if (progress != motion.progress()) {
      updateCamera();
    } else {
      boolean speedChanged = speed != motion.gaugeKmh();
      if (settledParked != motion.isSettledParked()) vehicleLayer.invalidate();
      if (roadPhase != motion.roadPhase()) dashLayer.invalidate();
      if (speedChanged) gaugeLayer.invalidate();
      if (windPhase != motion.windPhase() || (progress > .01f && speedChanged)) {
        windLayer.invalidate();
      }
    }
    scheduleMotion();
  }

  private void scheduleMotion() {
    updateTurnAtlas(SystemClock.uptimeMillis());
    if (motion.needsFrames()) {
      if (!framePending) {
        framePending = true;
        long delay = lastVsyncNanos == 0 ? 0
            : Math.max(0, (lastVsyncNanos + FRAME_INTERVAL_NS - System.nanoTime()) / 1_000_000L);
        choreographer.postFrameCallbackDelayed(frame, delay);
      }
    } else {
      if (framePending) choreographer.removeFrameCallback(frame);
      framePending = false;
      lastVsyncNanos = 0;
    }

    // Waiting for the GPS or a dwell threshold alone does not need animation frames.
    long next = motion.nextDeadline();
    if (next == alarmAt) return;
    removeCallbacks(alarm);
    alarmAt = next;
    if (next != YarisMotion.NO_DEADLINE) postDelayed(alarm, Math.max(0, next - SystemClock.uptimeMillis()));
  }

  @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
    super.onSizeChanged(width, height, oldWidth, oldHeight);
    updateDimensions();
  }

  private void updateDimensions() {
    sceneWidth = getWidth();
    sceneHeight = Math.max(0, getHeight() - footerHeight);
    prepareRoad();
    updateCamera();
  }

  private void updateCamera() {
    float width = sceneWidth;
    float height = sceneHeight;
    float progress = motion.progress();
    gaugeHeight = height * mix(.30f, .40f, smooth(progress));
    float approach = smooth((progress - .53f) / .33f);
    float departure = smooth((progress - .85f) / .15f);
    float orbit = smooth((progress - .047f) / .16f);
    float roll = smooth(progress / .16f);
    carCenter = width * .5f - 16f * density * roll * (1f - orbit)
        + width * .075f * (float) Math.sin(Math.PI * progress) * orbit * (1f - approach);

    // Fit the parked body and the floor mirror into a single area below the gauge.
    float parkedArea = height * .70f;
    float parkScale = Math.min(width * .82f / 470f, parkedArea * .94f / 411f);
    float parkedArtHeight = customParked ? 411f : REFLECTION_BOTTOM - PARKED_BODY_TOP;
    if (!customParked) {
      parkScale = Math.min(parkScale * PARKED_ENLARGEMENT, parkedArea * .98f / parkedArtHeight);
    }
    float parkGround = height * .30f + (parkedArea - parkedArtHeight * parkScale) * .49f
        + (ART_GROUND - PARKED_BODY_TOP) * parkScale;
    float driveScale = Math.min(width * .36f / 278f, height * .60f * .63f / 309f) * DRIVING_ENLARGEMENT;
    carScale = mix(parkScale, driveScale * 1.10f, approach)
        - driveScale * .10f * departure - parkScale * .033f * roll * (1f - approach);
    carGround = mix(parkGround, height * .93f, approach) - 9f * density * roll * (1f - approach)
        + height * .013f * approach * (1f - departure);
    float left = carCenter - ART_WIDTH * carScale * .5f;
    float top = carGround - ART_GROUND * carScale;
    artDst.set(left, top, left + ART_WIDTH * carScale, top + ART_HEIGHT * carScale);
    invalidateLayers();
  }

  private void invalidateLayers() {
    backgroundLayer.invalidate();
    dashLayer.invalidate();
    vehicleLayer.invalidate();
    windLayer.invalidate();
    gaugeLayer.invalidate();
  }

  private void drawBackground(Canvas c) {
    float progress = motion.progress();
    c.save();
    c.clipRect(0, 0, sceneWidth, sceneHeight);
    if (!palette.night) {
      drawGlow(c, dayRose, sceneWidth * .74f, sceneHeight * .18f,
          sceneWidth * .26f, sceneHeight * .37f, 1f);
    }
    drawGlow(c, palette.night ? nightShowroom : dayShowroom, sceneWidth * .5f, sceneHeight * .58f,
        sceneWidth * .68f, sceneHeight * .69f, 1f - progress * .76f);
    c.restore();
    if (progress > .01f) {
      drawRoadBase(c, sceneWidth, sceneHeight, progress, carCenter, carGround, carScale);
    }
  }

  private void drawVehicle(Canvas c) {
    float progress = motion.progress();
    if (customParked || parkedBmp == null || drivingBmp == null) {
      drawEndpointTransition(c, carCenter, carGround, sceneWidth, sceneHeight, carScale, progress);
    } else {
      drawApprovedYaris(c, carCenter, carGround, carScale, progress);
    }
  }

  private void drawApprovedYaris(Canvas c, float center, float ground, float scale, float progress) {
    // Fade the fixed reflection as the wheels turn away from its contact points.
    float mirror = 1f - smooth(progress / .061f);
    float floor = 1f - smooth(progress / .16f);
    drawParkedFloor(c, scale, floor, mirror);

    float carWidth = mix(470f, 278f, smooth((progress - .68f) / .32f)) * scale;
    drawGlow(c, shadow, center, ground - density * 2, carWidth * .53f, carWidth * .075f, 1f - floor);
    float pose = drawTurnFrame(c, progress);

    c.save();
    c.translate(artDst.left, artDst.top);
    c.scale(scale, scale);
    drawVehicleLamps(c, pose);
    drawMarkers(c, 1f - smooth(progress / .048f));
    c.restore();
  }

  private void drawParkedFloor(Canvas c, float scale, float alpha, float mirrorAlpha) {
    if (alpha <= .01f) return;
    c.save();
    c.translate(artDst.left, artDst.top);
    c.scale(scale, scale);
    if (palette.night && mirrorAlpha > .01f) {
      drawParkedBeam(c, 0, 170f, 21f, mirrorAlpha * .57f);
      drawParkedBeam(c, 2, 239f, 28f, mirrorAlpha * .81f);
    }
    drawFloorOval(c, shadow, 161f, 314f, 111f, 14f, 8f, alpha * .98f);
    drawFloorOval(c, shadow, 373f, 289f, 125f, 15f, -19.5f, alpha * .92f);
    drawFloorOval(c, shadow, 276f, 330f, 40f, 10f, -14f, alpha);
    drawFloorOval(c, shadow, 474f, 260f, 32f, 8f, -19.5f, alpha);
    if (parkedMirror != null && mirrorAlpha > .01f) {
      mirrorDst.set(REFLECTION_LEFT, REFLECTION_TOP, REFLECTION_RIGHT, REFLECTION_BOTTOM);
      mirrorPaint.setAlpha(Math.round(255 * mirrorAlpha));
      c.drawBitmap(parkedMirror, null, mirrorDst, mirrorPaint);
      if (palette.night) {
        drawFloorOval(c, headlight, REFLECTED_HEADLIGHTS[0], REFLECTED_HEADLIGHTS[1],
            4.7f, 1.6f, 65f, mirrorAlpha * .45f);
        drawFloorOval(c, headlight, REFLECTED_HEADLIGHTS[2], REFLECTED_HEADLIGHTS[3],
            10.5f, 3f, 16f, mirrorAlpha * .59f);
      }
    }
    c.restore();
  }

  private void drawParkedBeam(Canvas c, int lamp, float reach, float spread, float alpha) {
    // Use the midpoint of the two lens positions as the floor anchor.
    float x = (FRONT_LAMPS[0][lamp] + REFLECTED_HEADLIGHTS[lamp]) * .5f;
    float y = (FRONT_LAMPS[0][lamp + 1] + REFLECTED_HEADLIGHTS[lamp + 1]) * .5f;
    c.save();
    c.translate(x, y);
    c.rotate(160.5f); // Forward along the axis between the two visible tire contacts.
    c.scale(reach, spread);
    c.concat(PARKED_BEAM_TAPER);
    drawGlow(c, floorLight, .5f, 0f, .5f, 1f, alpha);
    c.restore();
  }

  private void drawFloorOval(Canvas c, Shader shader, float x, float y, float rx, float ry,
      float angle, float alpha) {
    c.save();
    c.rotate(angle, x, y);
    drawGlow(c, shader, x, y, rx, ry, alpha);
    c.restore();
  }

  private void drawTurnTile(Canvas c, int tile) {
    int x = tile % ATLAS_COLUMNS * CELL_WIDTH;
    int y = tile / ATLAS_COLUMNS * CELL_HEIGHT;
    atlasSrc.set(x, y, x + CELL_WIDTH, y + CELL_HEIGHT);
    float sx = artDst.width() / FRAME_WIDTH;
    float sy = artDst.height() / FRAME_HEIGHT;
    float left = artDst.left + FRAME_LEFT * sx;
    tileDst.set(left, artDst.top, left + CELL_WIDTH * sx, artDst.top + CELL_HEIGHT * sy);
    c.drawBitmap(turnAtlas, atlasSrc, tileDst, bitmapPaint);
  }

  private float drawTurnFrame(Canvas c, float progress) {
    bitmapPaint.setAlpha(255);
    if (progress <= POSE_MIDPOINTS[0]) {
      c.drawBitmap(parkedBmp, null, artDst, bitmapPaint);
      return 0f;
    }
    if (progress >= POSE_MIDPOINTS[ATLAS_FRAMES]) {
      c.drawBitmap(drivingBmp, null, artDst, bitmapPaint);
      return 1f;
    }
    if (turnAtlas == null) {
      bitmapPaint.setAlpha(Math.round(255 * (1f - progress)));
      c.drawBitmap(parkedBmp, null, artDst, bitmapPaint);
      bitmapPaint.setAlpha(Math.round(255 * progress));
      c.drawBitmap(drivingBmp, null, artDst, bitmapPaint);
      bitmapPaint.setAlpha(255);
      return progress;
    }
    int midpoint = Arrays.binarySearch(POSE_MIDPOINTS, progress);
    int frameIndex = midpoint >= 0 ? midpoint : -midpoint - 1;
    drawTurnTile(c, frameIndex - 1);
    return smooth(frameIndex / (float) (ATLAS_FRAMES + 1));
  }

  /** Custom photos stay available as the parked image, including their own reflection. */
  private void drawEndpointTransition(Canvas c, float center, float ground, float width, float height,
      float scale, float progress) {
    float fade = smooth(progress);
    float parkedAlpha = 1f - fade;
    if (parkedBmp != null && parkedAlpha > .01f) {
      if (customParked) {
        float imageScale = Math.min(width * .72f / parkedBmp.getWidth(), height * .47f / parkedBmp.getHeight());
        float bodyWidth = parkedBmp.getWidth() * imageScale;
        float bodyHeight = parkedBmp.getHeight() * imageScale;
        float left = center - bodyWidth * .5f;
        if (parkedMirror != null) {
          mirrorDst.set(left, ground, left + bodyWidth, ground + parkedMirror.getHeight() * imageScale * .64f);
          mirrorPaint.setAlpha(Math.round(255 * parkedAlpha));
          c.drawBitmap(parkedMirror, null, mirrorDst, mirrorPaint);
        }
        drawGlow(c, shadow, center, ground - density * 2, bodyWidth * .54f, bodyWidth * .074f, parkedAlpha);
        mirrorDst.set(left, ground - bodyHeight, left + bodyWidth, ground);
        bitmapPaint.setAlpha(Math.round(255 * parkedAlpha));
        c.drawBitmap(parkedBmp, null, mirrorDst, bitmapPaint);
      } else {
        drawParkedFloor(c, scale, parkedAlpha, parkedAlpha);
        bitmapPaint.setAlpha(Math.round(255 * parkedAlpha));
        c.drawBitmap(parkedBmp, null, artDst, bitmapPaint);
        if (palette.night) {
          c.save();
          c.translate(artDst.left, artDst.top);
          c.scale(scale, scale);
          drawLampPair(c, FRONT_LAMPS[0], FRONT_LAMPS[0], 0f, parkedAlpha, false);
          c.restore();
        }
      }
    }
    if (drivingBmp != null && fade > .01f) {
      bitmapPaint.setAlpha(Math.round(255 * fade));
      c.drawBitmap(drivingBmp, null, artDst, bitmapPaint);
      c.save();
      c.translate(artDst.left, artDst.top);
      c.scale(scale, scale);
      if (palette.night) {
        float[] lamps = REAR_LAMPS[REAR_LAMPS.length - 1];
        drawLampPair(c, lamps, lamps, 0f, fade, true);
      }
      drawPlateLight(c, PLATE_CORNERS.length - 1, 1f, fade);
      c.restore();
    }
  }

  private void drawMarkers(Canvas c, float alpha) {
    if (alpha <= .001f) return;
    drawGlow(c, amberGlow, 70f, 203f, 7f, 9f, alpha * .53f);
    drawGlow(c, amberGlow, 228f, 228f, 25f, 9f, alpha * .48f);
    artPaint.setColor(ThemePalette.withAlpha(0xFFFFA62A, Math.round((palette.night ? 131f : 105f) * alpha)));
    c.drawPath(farMarker, artPaint);
    c.drawPath(nearMarker, artPaint);
  }

  private void drawVehicleLamps(Canvas c, float progress) {
    if (palette.night && progress < .61f) {
      int next = nextLampPose(FRONT_LAMP_POSES, progress);
      float fraction = lampFraction(FRONT_LAMP_POSES, next, progress);
      drawLampPair(c, FRONT_LAMPS[next - 1], FRONT_LAMPS[next], fraction,
          1f - smooth((progress - .34f) / .27f), false);
    }
    if (progress > .365f) {
      int next = nextLampPose(REAR_LAMP_POSES, progress);
      float fraction = lampFraction(REAR_LAMP_POSES, next, progress);
      if (palette.night) {
        drawLampPair(c, REAR_LAMPS[next - 1], REAR_LAMPS[next], fraction,
            smooth((progress - .365f) / .22f), true);
      }
      drawPlateLight(c, next, fraction, smooth((progress - .55f) / .40f));
    }
  }

  private void drawPlateLight(Canvas c, int next, float fraction, float strength) {
    if (strength <= .002f) return;
    float[] from = PLATE_CORNERS[next - 1];
    float[] to = PLATE_CORNERS[next];
    for (int i = 0; i < plateCorners.length; i++) {
      plateCorners[i] = mix(from[i], to[i], fraction);
    }
    if (!plateProjection.setPolyToPoly(PLATE_UNIT_QUAD, 0, plateCorners, 0, 4)) return;
    c.save();
    c.concat(plateProjection);
    // Keep the light source under the handle and let the spill fade before the bottom edge.
    float light = strength * (palette.night ? 1f : .67f);
    drawGlow(c, shadow, .5f, -.10f, .43f, .16f, light * .62f);
    drawGlow(c, plateLamp, .5f, -.067f, .25f, .12f, light);
    c.clipRect(0f, 0f, 1f, 1f);
    c.concat(PLATE_LIGHT_SPREAD);
    drawGlow(c, plateLight, .5f, 0f, .5f, 1f, light);
    c.restore();
  }

  private static int nextLampPose(float[] poses, float progress) {
    int next = 1;
    while (next < poses.length - 1 && progress > poses[next]) next++;
    return next;
  }

  private static float lampFraction(float[] poses, int next, float progress) {
    return (progress - poses[next - 1]) / (poses[next] - poses[next - 1]);
  }

  private void drawLampPair(Canvas c, float[] from, float[] to, float fraction, float strength, boolean rear) {
    Shader lamp = rear ? taillight : headlight;
    for (int i = 0; i < 4; i += 2) {
      drawGlow(c, lamp, mix(from[i], to[i], fraction), mix(from[i + 1], to[i + 1], fraction),
          19f, rear ? 8f : 10f, strength);
    }
  }

  private void prepareRoad() {
    float width = sceneWidth;
    float height = sceneHeight;
    if (width <= 0f || height <= 0f) return;
    float horizon = height * ROAD_HORIZON;
    // The road continues behind the transparent footer of the stage.
    float bottom = getHeight();
    float center = width * .5f;
    road.reset();
    road.moveTo(center - width * .055f, horizon);
    road.lineTo(center + width * .055f, horizon);
    road.lineTo(width * .97f, bottom);
    road.lineTo(width * .03f, bottom);
    road.close();

    int roadTop = palette.night ? 0x00181A20 : 0x0016356B;
    int roadBottom = palette.night ? 0xC816181E : 0xC8122C5B;
    roadGradient = new LinearGradient(0, horizon, 0, bottom, roadTop, roadBottom, Shader.TileMode.CLAMP);
    int edgeTop = ThemePalette.withAlpha(palette.windColor, 0);
    int edgeNear = ThemePalette.withAlpha(palette.windColor, 160);
    if (bottom > height) {
      float footerStart = (height - horizon) / (bottom - horizon);
      edgeGradient = new LinearGradient(0, horizon, 0, bottom,
          new int[]{edgeTop, edgeNear, ThemePalette.withAlpha(palette.windColor, 54),
              ThemePalette.withAlpha(palette.windColor, 16)},
          new float[]{0f, footerStart * .96f, footerStart, 1f}, Shader.TileMode.CLAMP);
    } else {
      edgeGradient = new LinearGradient(0, horizon, 0, bottom, edgeTop, edgeNear, Shader.TileMode.CLAMP);
    }
  }

  private void drawRoadBase(Canvas c, float width, float height, float progress,
      float center, float ground, float scale) {
    float horizon = height * ROAD_HORIZON;
    float bottom = getHeight();
    float vanish = width * .5f;
    drawRoadside(c, width, height, horizon, smooth((progress - .22f) / .68f));
    setArtShader(roadGradient, progress);
    c.drawPath(road, artPaint);

    if (palette.night) {
      float lights = progress * smooth((progress - .63f) / .28f);
      float nose = ground - 304f * scale;
      float lookAhead = Math.max(horizon + 15f * density, nose - 17f * density);
      float lampCenter = mix(center - 48f * scale, vanish, smooth((progress - .75f) / .25f));
      float reach = Math.max(13f * density, (nose - horizon) * .56f);
      c.save();
      c.clipRect(0, horizon, width, height);
      drawGlow(c, roadLight, lampCenter - 54f * scale, lookAhead, width * .127f, reach, lights * .86f);
      drawGlow(c, roadLight, lampCenter + 54f * scale, lookAhead, width * .127f, reach, lights * .86f);
      c.restore();
    }

    setArtShader(edgeGradient, progress);
    artPaint.setStrokeWidth(2f * density);
    c.drawLine(vanish - width * .055f, horizon, width * .04f, bottom, artPaint);
    c.drawLine(vanish + width * .055f, horizon, width * .96f, bottom, artPaint);
    setArtShader(null, 1f);
  }

  private void drawRoadside(Canvas c, float width, float height, float horizon, float opacity) {
    if (opacity <= .002f) return;
    c.save();
    c.translate(0f, horizon);
    c.scale(width, Math.min(width * .19f, height * .132f));
    int buildingColor = palette.night ? 0xFF0D0D12 : 0xFF080F22;
    setArtShader(palette.night ? nightHills : dayHills, opacity);
    c.drawPath(DISTANT_HILLS, artPaint);
    setArtShader(null, 1f);
    artPaint.setColor(ThemePalette.withAlpha(buildingColor, Math.round(212f * opacity)));
    c.drawPath(ROADSIDE_BUILDINGS, artPaint);
    c.restore();
  }

  private static Path createDistantHills() {
    // The profiles meet the horizon outside the road mouth (.445 to .555).
    Path hills = new Path();
    hills.moveTo(0f, .50f);
    hills.lineTo(0f, -.36f);
    hills.cubicTo(.05f, -.37f, .09f, -.73f, .16f, -.70f);
    hills.cubicTo(.22f, -.68f, .23f, -.37f, .29f, -.36f);
    hills.cubicTo(.34f, -.35f, .395f, -.12f, .441f, .035f);
    hills.lineTo(.396f, .50f);
    hills.close();
    hills.moveTo(.559f, .035f);
    hills.cubicTo(.61f, -.10f, .64f, -.43f, .704f, -.40f);
    hills.cubicTo(.78f, -.38f, .82f, -.65f, .88f, -.66f);
    hills.cubicTo(.93f, -.66f, .97f, -.48f, 1f, -.58f);
    hills.lineTo(1f, .50f);
    hills.lineTo(.604f, .50f);
    hills.close();
    return hills;
  }

  private static Path createRoadsideBuildings() {
    Path buildings = new Path();
    addBuilding(buildings, 0f, .044f, .28f, 0f);
    addBuilding(buildings, .038f, .085f, .22f, .12f);
    addBuilding(buildings, .081f, .120f, .35f, 0f);
    addBuilding(buildings, .137f, .175f, .19f, .12f);
    addBuilding(buildings, .181f, .232f, .24f, 0f);
    addBuilding(buildings, .225f, .250f, .14f, 0f);
    addBuilding(buildings, .269f, .310f, .22f, .10f);
    addBuilding(buildings, .305f, .340f, .15f, 0f);
    addBuilding(buildings, .354f, .383f, .11f, .09f);
    addBuilding(buildings, .393f, .420f, .085f, 0f);

    addBuilding(buildings, .579f, .603f, .065f, .06f);
    addBuilding(buildings, .613f, .641f, .10f, 0f);
    addBuilding(buildings, .648f, .683f, .15f, .10f);
    addBuilding(buildings, .682f, .728f, .24f, 0f);
    addBuilding(buildings, .727f, .747f, .14f, 0f);
    addBuilding(buildings, .759f, .806f, .25f, .13f);
    addBuilding(buildings, .806f, .849f, .19f, 0f);
    addBuilding(buildings, .846f, .884f, .32f, 0f);
    addBuilding(buildings, .896f, .933f, .22f, .12f);
    addBuilding(buildings, .939f, .974f, .35f, 0f);
    addBuilding(buildings, .968f, 1f, .25f, .10f);
    return buildings;
  }

  private static void addBuilding(Path path, float left, float right, float wall, float roof) {
    path.moveTo(left, .035f);
    path.lineTo(left, -wall);
    if (roof > 0f) path.lineTo((left + right) * .5f, -wall - roof);
    path.lineTo(right, -wall);
    path.lineTo(right, .035f);
    path.close();
  }

  private void drawRoadDashes(Canvas c, float width, float height, float alpha) {
    if (alpha <= .01f) return;
    float horizon = height * ROAD_HORIZON;
    float bottom = getHeight();
    float footerSpan = Math.max(1f, bottom - height);
    float vanish = width * .5f;
    int dashCount = 5;
    for (int i = 0; i < dashCount; i++) {
      float a = (i + motion.roadPhase()) / dashCount;
      float b = Math.min(1f, a + .085f);
      float start = a * a;
      float end = b * b;
      float y1 = mix(horizon, bottom, start);
      float y2 = mix(horizon, bottom, end);
      float w1 = (1f + start * 4.2f) * density;
      float w2 = (1f + end * 5.2f) * density;
      dash.reset();
      dash.moveTo(vanish - w1, y1);
      dash.lineTo(vanish + w1, y1);
      dash.lineTo(vanish + w2, y2);
      dash.lineTo(vanish - w2, y2);
      dash.close();
      float footerFade = 1f - .65f * Math.max(0f, (y2 - height) / footerSpan);
      artPaint.setColor(ThemePalette.withAlpha(palette.windColor, Math.round(135f * alpha * end * footerFade)));
      c.drawPath(dash, artPaint);
    }
  }

  private void drawPerspectiveWind(Canvas c) {
    float speed = motion.gaugeKmh();
    if (speed <= 8f) return;
    float speedNorm = Math.max(0f, Math.min(1f, (speed - 8f) / 122f));
    float intensity = smooth(motion.progress()) * (0.30f + 0.70f * (float) Math.sqrt(speedNorm));
    if (intensity < .05f) return;
    float extraWind = .65f * smooth((speed - 50f) / 40f);
    int lineCount = extraWind > 0f ? WIND_SIDE.length : BASE_WIND_LINES;
    float streak = 0.14f + 0.12f * speedNorm;
    float center = sceneWidth * .5f;
    float horizon = sceneHeight * ROAD_HORIZON;
    for (int i = 0; i < lineCount; i++) {
      float phase = (motion.windPhase() + i * .23f) % 1f;
      float start = phase * phase;
      float end = Math.min(1f, (phase + streak) * (phase + streak));
      float x = center + WIND_SIDE[i] * sceneWidth * .54f;
      float y = sceneHeight * WIND_HEIGHT[i];
      float strength = i < BASE_WIND_LINES ? 1f : extraWind;
      int alpha = Math.round(88f * intensity * strength * (1f - Math.abs(phase - .5f) * 1.6f));
      if (alpha <= 4) continue;
      windPaint.setStrokeWidth((0.9f + 0.9f * end) * density);
      windPaint.setColor(ThemePalette.withAlpha(palette.windColor, alpha));
      c.drawLine(mix(center, x, start), mix(horizon, y, start),
          mix(center, x, end), mix(horizon, y, end), windPaint);
    }
  }

  private void setArtShader(Shader shader, float alpha) {
    artPaint.setShader(shader);
    artPaint.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, alpha))));
  }

  private static Shader glow(int center, int edge) {
    return new RadialGradient(0, 0, 1f, new int[]{center, edge, Color.TRANSPARENT},
        new float[]{0, .51f, 1}, Shader.TileMode.CLAMP);
  }

  private void drawGlow(Canvas c, Shader shader, float x, float y, float rx, float ry, float alpha) {
    if (alpha <= .002f || rx <= 0f || ry <= 0f) return;
    c.save();
    c.translate(x, y);
    c.scale(rx, ry);
    setArtShader(shader, alpha);
    c.drawCircle(0, 0, 1f, artPaint);
    setArtShader(null, 1f);
    c.restore();
  }

  private void drawMinimalistSpeedArc(Canvas c, float width, float gaugeHeight) {
    float rx = Math.min(width * .29f, gaugeHeight * .57f / .86f);
    float ry = rx * .86f;
    float cx = width * .5f;
    float cy = gaugeHeight * .73f;
    arcRect.set(cx - rx, cy - ry, cx + rx, cy + ry);
    float startAngle = ARC_START;
    float sweep = ARC_SWEEP;
    float stroke = Math.max(3f * density, rx * .068f);
    arcBgPaint.setStrokeWidth(stroke);
    arcBgPaint.setColor(ThemePalette.withAlpha(palette.textSecondary, 55));
    c.drawArc(arcRect, startAngle, sweep, false, arcBgPaint);

    for (int i = 0; i < TICK_X.length; i++) {
      boolean major = i % 5 == 0;
      float x = TICK_X[i];
      float y = TICK_Y[i];
      float innerX = rx + stroke * .65f;
      float innerY = ry + stroke * .65f;
      float tick = (major ? 6f : 3f) * density;
      tickPaint.setColor(ThemePalette.withAlpha(palette.textSecondary, major ? 150 : 75));
      c.drawLine(cx + x * innerX, cy + y * innerY, cx + x * (innerX + tick), cy + y * (innerY + tick), tickPaint);
    }

    float displaySpeed = mph ? motion.gaugeKmh() / 1.609344f : motion.gaugeKmh();
    float portion = Math.max(0f, Math.min(1f, displaySpeed / maxSpeedLimit));
    if (portion > .005f) {
      ensureArcShader(cx, cy);
      arcBarPaint.setStrokeWidth(stroke);
      arcBarPaint.setShader(arcSweepShader);
      c.drawArc(arcRect, startAngle, sweep * portion, false, arcBarPaint);
    }

    numPaint.setColor(palette.textPrimary);
    numPaint.setTextSize(Math.max(26f * density, rx * .48f));
    int speed = Math.round(displaySpeed < 1.5f ? 0f : displaySpeed);
    if (speed != shownSpeed) {
      shownSpeed = speed;
      speedText = String.valueOf(speed);
    }
    c.drawText(speedText, cx, cy - ry * .10f, numPaint);
    unitPaint.setColor(palette.textSecondary);
    unitPaint.setTextSize(11f * density);
    c.drawText(mph ? "MPH" : "KM/H", cx, cy + ry * .13f, unitPaint);
  }

  private void ensureArcShader(float cx, float cy) {
    if (arcSweepShader != null && cx == lastArcCx && cy == lastArcCy
        && maxSpeedLimit == lastArcLimit && mph == lastArcMph) {
      return;
    }
    lastArcCx = cx;
    lastArcCy = cy;
    lastArcLimit = maxSpeedLimit;
    lastArcMph = mph;
    float blueCut = mph ? 37f : 60f;
    float blueFrac = Math.max(0.05f, Math.min(0.85f, blueCut / maxSpeedLimit));
    float amberFrac = blueFrac + (1f - blueFrac) * 0.5f;
    float span = ARC_SWEEP / 360f;
    SweepGradient sg = new SweepGradient(cx, cy,
        new int[]{0xFF10B981, 0xFF38BDF8, 0xFFF59E0B, 0xFFEF4444, 0xFFEF4444, 0xFF10B981},
        new float[]{0f, blueFrac * span, amberFrac * span, span, span + 0.05f, 0.92f});
    arcShaderMatrix.setRotate(ARC_START, cx, cy);
    sg.setLocalMatrix(arcShaderMatrix);
    arcSweepShader = sg;
  }

  private static float smooth(float value) {
    float t = Math.max(0f, Math.min(1f, value));
    return t * t * (3f - 2f * t);
  }

  private static float mix(float from, float to, float fraction) { return from + (to - from) * fraction; }
}
