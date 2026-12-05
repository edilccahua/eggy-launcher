package io.github.kesh2k.keshcar;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.location.Address;
import android.location.Geocoder;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Yaris Car Launcher v3 — Pure OLED Night / Deep Midnight Blue Day automotive dashboard.
 * - Left rail: ONLY the 5 menu buttons (Navi, BT, All Apps center, FM Radio, Settings).
 * - Center stage: Minimalist needle-less speed arc + large numeric speed + Yaris 2008 launch transition
 *   into straight-rear highway view.
 * - Unified blurred right card: Date + Bright Clock + Status, FM Dial, and Expressive Music Player
 *   with thin-outline transport icons and large album art.
 */
public class Home extends Activity {
  static final String USER_AGENT = "YarisCarLauncher/3.0";
  static final int REQ_LOCATION = 31;
  static final int REQ_AUDIO = 32;
  static final int REQ_PICK_PHOTO = 41;
  static final String CAR_PHOTO_FILE = "car_photo";
  static final float KM_PER_MI = 1.609344f;

  static final int THEME_AUTO = 0;
  static final int THEME_DARK = 1;  // Night: Pure OLED #000000
  static final int THEME_LIGHT = 2; // Day: Deep Midnight Blue

  static final String[][][] DOCK_DEFAULTS = {
      {{"app.organicmaps.web", null}, {"app.organicmaps", null}, {"com.google.android.apps.maps", null}, {"com.waze", null}},
      {{"com.autochips.bluetooth", null}, {"com.jancar.bluetooth", null}, {"com.syu.bt", null}, {"com.android.dialer", null}},
      {}, // Slot 2 (Center): All Apps
      {{"com.android.fmradio", null}, {"com.acloud.stub.extradio", null}, {"com.jancar.radio", null}, {"com.syu.radio", null}},
      {}, // Slot 4 (Bottom): Settings (customizable)
  };
  static final int ITEM_NAVI = 0;
  static final int ITEM_HOME = 1;
  static final int ITEM_APPS = 2;
  static final int ITEM_SETTINGS = 3;
  static final int ITEM_CUSTOM_0 = 10;
  static final int ITEM_CUSTOM_1 = 11;
  static final int ITEM_CUSTOM_2 = 12;

  static final String SLOT_BT = "bt";
  static final String SLOT_FM = "fm";
  static final String SLOT_TRIPS = "trips";
  static final String SLOT_APP = "app";
  static final String[] DEFAULT_CUSTOM_SLOTS = {SLOT_BT, SLOT_FM, SLOT_TRIPS};
  static final int ASSIGN_CUSTOM_SLOT_BASE = 10;
  static final String[] NAV_PACKAGES = {
      "app.organicmaps.web", "app.organicmaps", "com.google.android.apps.maps", "com.waze",
      "net.osmand", "net.osmand.plus", "com.sygic.aura",
      "com.here.app.maps", "com.generalmagic.magicearth", "com.tomtom.gplay.navapp"
  };
  static final int[] DEMO_SPEEDS = {0, 45, 90, 130};
  private static final float CAMERA_MAX_POSITION_ERROR_M = 25f;
  private static final float CAMERA_MAX_SPEED_ERROR_MPS = 1.5f;
  static final int[] SPEED_LIMITS = {120, 150, 200, 300};

  final Handler ui = new Handler(Looper.getMainLooper());
  final ExecutorService bgExec = Executors.newFixedThreadPool(2);
  SharedPreferences sp;
  ThemePalette pal = ThemePalette.NIGHT;
  TripStore trips;

  int themeMode = THEME_AUTO;
  boolean showConnIcons = true;
  boolean showWeather = false;
  boolean showFmCard = true;
  boolean mph = false;
  int speedLimit = 150;
  boolean demoModeEnabled = false;
  int demoSpeedIdx = 0;
  float fmFreq = 93.5f;
  int railCount = 5;
  String[] railCustomModes = {SLOT_BT, SLOT_FM, SLOT_TRIPS};
  int activeRailItem = ITEM_HOME;

  double vehicleOdoM = 0d;
  float vehicleMaxKmh = 0f;
  long lastOdoSavedAt = 0L;
  Location lastOdoLoc;

  SwipeRoot root;
  FrameLayout contentArea;
  LinearLayout homeContent;
  FrameLayout drawerOverlay;
  FrameLayout settingsOverlay;
  ScrollView settingsScroll;
  LinearLayout settingsList;
  FrameLayout historyOverlay;
  LinearLayout historyBody;
  TextView liveDistV, liveTimeV, liveAvgV, liveMaxV, liveOriginV;
  volatile boolean resolvingStartPlace = false;
  boolean activityResumed = false;

  // Left rail
  LinearLayout railPanel, railSlotsCol;
  private View[] railGlows = new View[0];
  private FrameLayout[] railBtns = new FrameLayout[0];
  private ImageView[] railIconViews = new ImageView[0];
  private int[] railItemIds = new int[0];
  private boolean[] railIsCustom = new boolean[0];

  // Center open vehicle stage
  YarisStageView carStage;
  TextView stageMaxLabel, stageDistLabel, stageMaxVal, stageDistVal, stageMaxUnit, stageDistUnit, stageCarTitle, stageTripBtn;

  // Right separate cards (Frameless Status+Clock, FM Radio Card, Expressive Music Card)
  LinearLayout fmCard;
  FmDialView fmDial;
  TextView fmLabel, fmFreqText, fmUnit;
  TextView statusDate, statusClock, statusAmPm, weatherChip;
  ImageView statusGps, statusWifi, statusBt;
  FrameLayout mediaCardRoot;
  ImageView mediaBgBlur;
  View mediaScrim;
  GradientDrawable mediaBorder;
  TextView mediaBadge, mediaTitle, mediaArtist, mediaPos, mediaDur;
  ImageView mediaArt, btnPrev, btnPlay, btnNext;
  WavyProgressView mediaWave;

  // Services
  LocationManager lm;
  Location lastLoc;
  Location lastTripLoc;
  int satUsed = 0;
  boolean gpsFix = false;
  float lastMps = 0f;
  long lastWeatherAt = 0L;
  String cachedWeather = null;
  volatile boolean fetchingWeather = false;

  MediaSessionManager msm;
  ComponentName mediaListenerComp;
  MediaController mediaCtl;
  boolean noMediaAccess = false;
  String shownMediaKey = null;
  private int mediaArtSeed;
  private int gpsIconColor;

  static final class LocalTrack {
    final Uri uri;
    final String title, artist;
    final long durationMs, albumId;
    volatile Bitmap art;
    LocalTrack(Uri uri, String title, String artist, long durationMs, long albumId) {
      this.uri = uri; this.title = title; this.artist = artist;
      this.durationMs = durationMs; this.albumId = albumId;
    }
  }
  volatile List<LocalTrack> localTracks;
  volatile boolean localScanning = false;
  int localIdx = 0;
  MediaPlayer localPlayer;
  boolean localPlaying = false;

  static final class AppItem {
    final ResolveInfo info;
    String label;
    final String pkg, cls;
    volatile Drawable icon;
    AppItem(ResolveInfo info, String label, String pkg, String cls) {
      this.info = info;
      this.label = label;
      this.pkg = pkg;
      this.cls = cls;
    }
  }
  volatile List<AppItem> cachedApps;
  volatile boolean appsPreloading = false;

  Bitmap drivingBmp, mediaBlurBmp;
  private int carArtRequest;

  // ---------- Locale Override ----------

  @Override protected void attachBaseContext(Context newBase) {
    SharedPreferences p = newBase.getSharedPreferences("home", MODE_PRIVATE);
    String lang = p.getString("lang", "auto");
    if (!"auto".equals(lang)) {
      Locale loc = new Locale(lang);
      Locale.setDefault(loc);
      Configuration cfg = new Configuration(newBase.getResources().getConfiguration());
      cfg.setLocale(loc);
      super.attachBaseContext(newBase.createConfigurationContext(cfg));
      return;
    }
    super.attachBaseContext(newBase);
  }

  // ---------- Lifecycle ----------

  @Override protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    ThemePalette.initFonts(this);
    sp = getSharedPreferences("home", MODE_PRIVATE);
    trips = new TripStore(this);
    trips.load();

    themeMode = sp.getInt("theme_mode", THEME_AUTO);
    showConnIcons = sp.getBoolean("show_conn", true);
    showWeather = sp.getBoolean("show_weather", false);
    showFmCard = sp.getBoolean("show_fm", true);
    mph = sp.getBoolean("mph", false);
    speedLimit = sp.getInt("speed_limit", 150);
    demoModeEnabled = sp.getBoolean("demo_mode", false);
    fmFreq = sp.getFloat("fm_freq", 93.5f);
    railCount = Math.max(5, Math.min(7, sp.getInt("rail_count", 5)));
    for (int i = 0; i < 3; i++) {
      railCustomModes[i] = sp.getString("rail_slot_" + i, DEFAULT_CUSTOM_SLOTS[i]);
    }
    double rawOdo = Double.longBitsToDouble(sp.getLong("vehicle_odo_m", 0L));
    vehicleOdoM = (Double.isFinite(rawOdo) && rawOdo >= 0d) ? rawOdo : 0d;
    float rawMax = sp.getFloat("vehicle_max_kmh", 0f);
    vehicleMaxKmh = (Float.isFinite(rawMax) && rawMax >= 0f && rawMax < 350f) ? rawMax : 0f;
    activeRailItem = currentActiveRailItem();
    pal = ThemePalette.of(resolveNight());

    msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
    mediaListenerComp = new ComponentName(this, MediaListener.class);
    lm = (LocationManager) getSystemService(LOCATION_SERVICE);

    applySystemBars();
    setContentView(buildRoot());
    if (savedInstanceState != null) {
      demoSpeedIdx = Math.max(0, Math.min(DEMO_SPEEDS.length - 1, savedInstanceState.getInt("demoSpeedIdx")));
      if (demoSpeedIdx > 0) {
        carStage.restoreMotion(DEMO_SPEEDS[demoSpeedIdx], savedInstanceState.getBoolean("demoCameraDriving"));
      }
    }
    loadCarBitmaps();
    preloadAppsAsync();
    scanLocalTracksAsync();
    updateClockAndDate();
    updateConnectionIcons();
    updateTelemetryViews();
    updateSpeedDisplay();

    if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
      requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOCATION);
    }
  }

  private void updateStageActive() {
    boolean onHome = activityResumed && drawerOverlay == null && settingsOverlay == null && historyOverlay == null;
    if (carStage != null) carStage.setActive(onHome);
    if (ui != null) {
      ui.removeCallbacks(mediaProgressTick);
      if (onHome && isAnyMediaPlaying()) ui.post(mediaProgressTick);
    }
  }

  @Override protected void onResume() {
    super.onResume();
    activityResumed = true;
    applyResolvedTheme();
    updateStageActive();
    immersive();
    registerReceivers();
    startLocation();
    startMedia();
    updateClockAndDate();
    updateConnectionIcons();
    updateTelemetryViews();
    maybeFetchWeather();
  }

  @Override protected void onPause() {
    super.onPause();
    activityResumed = false;
    updateStageActive();
    ui.removeCallbacks(tripClockTick);
    ui.removeCallbacks(mediaProgressTick);
    trips.saveImmediate();
    saveVehicleStats(true);
    unregisterReceivers();
    stopLocation();
    stopMedia();
    sp.edit().putLong("stopped_at", System.currentTimeMillis()).apply();
  }

  @Override protected void onSaveInstanceState(Bundle outState) {
    super.onSaveInstanceState(outState);
    outState.putInt("demoSpeedIdx", demoSpeedIdx);
    if (carStage != null && demoSpeedIdx > 0) {
      outState.putBoolean("demoCameraDriving", carStage.isDriving());
    }
  }

  @Override protected void onDestroy() {
    ui.removeCallbacksAndMessages(null);
    carArtRequest++;
    stopLocalPlayer();
    bgExec.shutdownNow();
    if (carStage != null) {
      carStage.setActive(false);
      carStage.setBitmaps(null, null, null, false);
    }
    if (mediaBgBlur != null) mediaBgBlur.setImageDrawable(null);
    if (mediaBlurBmp != null && !mediaBlurBmp.isRecycled()) mediaBlurBmp.recycle();
    mediaBlurBmp = null;
    drivingBmp = null;
    super.onDestroy();
  }

  @Override public void onTrimMemory(int level) {
    super.onTrimMemory(level);
    if (carStage != null && (level == TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_RUNNING_CRITICAL
        || level >= TRIM_MEMORY_BACKGROUND)) {
      carStage.onMemoryPressure();
    }
    if (level >= TRIM_MEMORY_BACKGROUND && drawerOverlay == null && cachedApps != null) {
      for (AppItem item : cachedApps) item.icon = null;
    }
  }

  @Override public void onLowMemory() {
    super.onLowMemory();
    if (carStage != null) carStage.onMemoryPressure();
  }

  @Override public void onWindowFocusChanged(boolean hasFocus) {
    super.onWindowFocusChanged(hasFocus);
    if (hasFocus) immersive();
  }

  @Override public void onBackPressed() {
    if (drawerOverlay != null) { closeDrawer(); return; }
    if (historyOverlay != null) { closeHistory(); return; }
    if (settingsOverlay != null) { closeSettings(); return; }
  }

  @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
    if (req == REQ_LOCATION && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
      startLocation();
      refreshSettingsInPlace();
    } else if (req == REQ_AUDIO && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
      localTracks = null;
      scanLocalTracksAsync();
      refreshSettingsInPlace();
    }
  }

  @Override protected void onActivityResult(int req, int res, Intent data) {
    super.onActivityResult(req, res, data);
    if (req == REQ_PICK_PHOTO && res == RESULT_OK && data != null && data.getData() != null) {
      final android.net.Uri uri = data.getData();
      bgExec.execute(() -> {
        try {
          BitmapFactory.Options bounds = new BitmapFactory.Options();
          bounds.inJustDecodeBounds = true;
          try (InputStream in1 = getContentResolver().openInputStream(uri)) {
            if (in1 != null) BitmapFactory.decodeStream(in1, null, bounds);
          }
          int sample = 1;
          if (bounds.outWidth > 960) {
            while ((bounds.outWidth / (sample * 2)) >= 720) sample *= 2;
          }
          BitmapFactory.Options opts = new BitmapFactory.Options();
          opts.inSampleSize = sample;
          Bitmap b;
          try (InputStream in2 = getContentResolver().openInputStream(uri)) {
            b = in2 != null ? BitmapFactory.decodeStream(in2, null, opts) : null;
          }
          if (b != null) {
            int maxW = 720;
            if (b.getWidth() > maxW) {
              int nh = Math.round(b.getHeight() * (maxW / (float) b.getWidth()));
              Bitmap scaled = Bitmap.createScaledBitmap(b, maxW, nh, true);
              if (scaled != b) b.recycle();
              b = scaled;
            }
            try (FileOutputStream fos = new FileOutputStream(new File(getFilesDir(), CAR_PHOTO_FILE))) {
              b.compress(Bitmap.CompressFormat.PNG, 92, fos);
            }
            b.recycle();
            ui.post(() -> {
              if (isDestroyed() || isFinishing()) return;
              loadCarBitmaps();
              refreshSettingsInPlace();
            });
          }
        } catch (Exception ignored) {}
      });
    }
  }

  private boolean resolveNight() {
    if (themeMode == THEME_DARK) return true;
    if (themeMode == THEME_LIGHT) return false;
    int headlamp = Settings.System.getInt(getContentResolver(), "Headlamp", -1);
    if (headlamp >= 0) return headlamp == 1;
    int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
    return hour < 6 || hour >= 18;
  }

  private void applySystemBars() {
    Window w = getWindow();
    w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
    w.setStatusBarColor(pal.bg);
    w.setNavigationBarColor(pal.bg);
    immersive();
  }

  private void immersive() {
    getWindow().getDecorView().setSystemUiVisibility(
        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
  }

  private void switchThemeMode(int mode) {
    themeMode = mode;
    sp.edit().putInt("theme_mode", mode).apply();
    if (!applyResolvedTheme()) closeAllOverlays();
  }

  private boolean applyResolvedTheme() {
    ThemePalette resolved = ThemePalette.of(resolveNight());
    if (resolved == pal) return false;
    closeAllOverlays();
    pal = resolved;

    // The scene, decoded sprites, GPS and media session all belong to this same Home instance.
    root.setBackground(pal.rootBackground());
    railPanel.setBackground(pal.unifiedPanel(dp(22)));
    carStage.setPalette(pal);
    stageDistLabel.setTextColor(pal.textMuted);
    stageMaxLabel.setTextColor(pal.textMuted);
    if (stageDistUnit != null) stageDistUnit.setTextColor(pal.textSecondary);
    if (stageMaxUnit != null) stageMaxUnit.setTextColor(pal.textSecondary);
    stageCarTitle.setTextColor(pal.textSecondary);
    stageTripBtn.setTextColor(pal.textSecondary);
    statusAmPm.setTextColor(pal.textSecondary);
    statusDate.setTextColor(pal.textSecondary);
    fmCard.setBackground(pal.unifiedPanel(dp(18)));
    fmDial.setPalette(pal);
    fmLabel.setTextColor(pal.textSecondary);
    fmUnit.setTextColor(pal.textMuted);
    mediaCardRoot.setBackground(pal.unifiedPanel(dp(22)));
    mediaScrim.setBackgroundColor(pal.night ? 0xC40B0C10 : 0xB4081836);
    mediaBorder.setStroke(dp(1), pal.hairline);
    mediaBadge.setTextColor(pal.textSecondary);
    mediaArtist.setTextColor(pal.textSecondary);
    mediaPos.setTextColor(pal.textMuted);
    mediaDur.setTextColor(pal.textMuted);
    mediaArt.setBackground(pal.flatCard(dp(14), pal.surfaceElevated));
    if (mediaArt.getDrawable() instanceof Icons.Glyph) {
      mediaArt.setImageDrawable(Icons.of(Icons.NOTE, pal.textMuted));
    }
    updateMediaWaveColors();
    applySystemBars();
    updateConnectionIcons();
    return true;
  }

  // ---------- Receivers ----------

  private boolean receiversRegistered = false;
  private final BroadcastReceiver tickReceiver = new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent i) {
      updateClockAndDate();
      if (themeMode == THEME_AUTO && applyResolvedTheme()) return;
      updateConnectionIcons();
      maybeFetchWeather();
    }
  };
  private final BroadcastReceiver connReceiver = new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent i) {
      if (i != null && LocationManager.PROVIDERS_CHANGED_ACTION.equals(i.getAction())) {
        startLocation();
      }
      updateConnectionIcons();
      showMedia();
    }
  };
  private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent i) {
      cachedApps = null;
      preloadAppsAsync();
      rebuildRailSlots();
    }
  };
  private final ContentObserver headlampObserver = new ContentObserver(ui) {
    @Override public void onChange(boolean selfChange) {
      if (themeMode == THEME_AUTO) applyResolvedTheme();
    }
  };

  @SuppressWarnings("UnspecifiedRegisterReceiverFlag")
  private void registerReceiverCompat(BroadcastReceiver r, IntentFilter f, boolean exported) {
    if (Build.VERSION.SDK_INT >= 33) {
      registerReceiver(r, f, exported ? Context.RECEIVER_EXPORTED : Context.RECEIVER_NOT_EXPORTED);
    } else {
      registerReceiver(r, f);
    }
  }

  private void registerReceivers() {
    if (receiversRegistered) return;
    receiversRegistered = true;
    IntentFilter tf = new IntentFilter();
    tf.addAction(Intent.ACTION_TIME_TICK);
    tf.addAction(Intent.ACTION_TIME_CHANGED);
    tf.addAction(Intent.ACTION_TIMEZONE_CHANGED);
    registerReceiverCompat(tickReceiver, tf, true);

    IntentFilter cf = new IntentFilter();
    cf.addAction(WifiManager.WIFI_STATE_CHANGED_ACTION);
    cf.addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION);
    cf.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
    cf.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
    cf.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
    cf.addAction(BluetoothA2dp.ACTION_PLAYING_STATE_CHANGED);
    cf.addAction(LocationManager.PROVIDERS_CHANGED_ACTION);
    registerReceiverCompat(connReceiver, cf, true);

    IntentFilter pf = new IntentFilter();
    pf.addAction(Intent.ACTION_PACKAGE_ADDED);
    pf.addAction(Intent.ACTION_PACKAGE_REMOVED);
    pf.addDataScheme("package");
    registerReceiverCompat(pkgReceiver, pf, true);

    try {
      Uri headlampUri = Settings.System.getUriFor("Headlamp");
      if (headlampUri != null) {
        getContentResolver().registerContentObserver(headlampUri, false, headlampObserver);
      }
    } catch (Exception ignored) {}
  }

  private void unregisterReceivers() {
    if (!receiversRegistered) return;
    receiversRegistered = false;
    try { unregisterReceiver(tickReceiver); } catch (Exception ignored) {}
    try { unregisterReceiver(connReceiver); } catch (Exception ignored) {}
    try { unregisterReceiver(pkgReceiver); } catch (Exception ignored) {}
    try { getContentResolver().unregisterContentObserver(headlampObserver); } catch (Exception ignored) {}
  }

  // ---------- Root Layout ----------

  final class SwipeRoot extends FrameLayout {
    float x0, y0;
    long t0;
    boolean touchIgnored = false;
    final Rect hitRect = new Rect();
    SwipeRoot(Context c) { super(c); }
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
      if (drawerOverlay == null && settingsOverlay == null && historyOverlay == null) {
        switch (e.getActionMasked()) {
          case MotionEvent.ACTION_DOWN:
            x0 = e.getX(); y0 = e.getY(); t0 = e.getEventTime();
            int rx = Math.round(e.getRawX()), ry = Math.round(e.getRawY());
            touchIgnored = x0 < dp(86);
            if (!touchIgnored && railSlotsCol != null && railSlotsCol.getGlobalVisibleRect(hitRect)) {
              touchIgnored = hitRect.contains(rx, ry);
            }
            if (!touchIgnored && mediaWave != null && mediaWave.getVisibility() == View.VISIBLE && mediaWave.getGlobalVisibleRect(hitRect)) {
              hitRect.inset(-dp(10), -dp(16));
              touchIgnored = hitRect.contains(rx, ry);
            }
            break;
          case MotionEvent.ACTION_UP:
            if (!touchIgnored) {
              float dx = e.getX() - x0, dy = e.getY() - y0;
              if (dx < -dp(90) && -dx > 1.8f * Math.abs(dy) && (e.getEventTime() - t0) < 650) {
                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                touchIgnored = false;
                openDrawer(-1);
                return true;
              }
            }
            touchIgnored = false;
            break;
          case MotionEvent.ACTION_CANCEL:
            touchIgnored = false;
            break;
        }
      }
      return super.dispatchTouchEvent(e) || (drawerOverlay == null && settingsOverlay == null && historyOverlay == null && e.getActionMasked() == MotionEvent.ACTION_DOWN);
    }
  }

  private boolean isCompactHeight() {
    int hDp = Math.round(getResources().getDisplayMetrics().heightPixels / getResources().getDisplayMetrics().density);
    return hDp < 520;
  }

  private View buildRoot() {
    root = new SwipeRoot(this);
    root.setBackground(pal.rootBackground());

    final LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    root.addView(row, new FrameLayout.LayoutParams(-1, -1));

    // Handle display cutout safely on phones like Pixel 6 while staying edge-to-edge on 1280x720 head units
    if (Build.VERSION.SDK_INT >= 28) {
      root.setOnApplyWindowInsetsListener((v, insets) -> {
        DisplayCutout dc = insets.getDisplayCutout();
        if (dc != null) {
          row.setPadding(dc.getSafeInsetLeft(), 0, dc.getSafeInsetRight(), 0);
        } else {
          row.setPadding(0, 0, 0, 0);
        }
        return insets;
      });
    }

    // 1. Floating XYAuto-bordered Left Rail (persistent across Home, Apps & Settings!)
    LinearLayout.LayoutParams railLp = new LinearLayout.LayoutParams(railWidthForCount(railCount), -1);
    railLp.setMargins(dp(8), dp(8), dp(4), dp(8));
    row.addView(buildLeftRail(), railLp);

    // 2. Content Area (holds Home Stage + Right Panel, and hosts Drawer / Settings / History overlays)
    contentArea = new FrameLayout(this);
    row.addView(contentArea, new LinearLayout.LayoutParams(0, -1, 1));

    homeContent = new LinearLayout(this);
    homeContent.setOrientation(LinearLayout.HORIZONTAL);
    contentArea.addView(homeContent, new FrameLayout.LayoutParams(-1, -1));

    FrameLayout stage = buildCenterStage();
    homeContent.addView(stage, new LinearLayout.LayoutParams(0, -1, 1.22f));

    LinearLayout rightCol = buildRightPanel();
    homeContent.addView(rightCol, new LinearLayout.LayoutParams(0, -1, 0.98f));

    return root;
  }

  // ---------- 1. Left Rail (XYAuto bordered card + diffused glow active icons) ----------

  private View buildLeftRail() {
    LinearLayout rail = new LinearLayout(this);
    railPanel = rail;
    rail.setOrientation(LinearLayout.VERTICAL);
    rail.setGravity(Gravity.CENTER);
    rail.setBackground(pal.unifiedPanel(dp(22)));
    rail.setPadding(dp(4), dp(8), dp(4), dp(8));

    railSlotsCol = new LinearLayout(this);
    railSlotsCol.setOrientation(LinearLayout.VERTICAL);
    railSlotsCol.setGravity(Gravity.CENTER);
    rail.addView(railSlotsCol, new LinearLayout.LayoutParams(-1, -1));
    rebuildRailSlots();

    return rail;
  }

  private String[] findAutoPackage(int defaultSlot) {
    if (defaultSlot >= 0 && defaultSlot < DOCK_DEFAULTS.length) {
      for (String[] cand : DOCK_DEFAULTS[defaultSlot]) {
        if (launchIntent(cand[0], cand[1]) != null) {
          return new String[]{appLabel(cand[0]), cand[0], cand[1]};
        }
      }
    }
    return null;
  }

  private String[] getDockAssignment(int slot) {
    String raw = sp.getString("dock_slot_" + slot, null);
    if (raw != null && !raw.isEmpty()) {
      String[] p = raw.split("\\|", -1);
      if (p.length >= 2 && !p[1].isEmpty()) {
        return new String[]{p[0], p[1], p.length > 2 && !p[2].isEmpty() ? p[2] : null};
      }
    }
    return findAutoPackage(slot);
  }

  private void saveDockAssignment(int slot, String[] data) {
    if (data == null) sp.edit().remove("dock_slot_" + slot).apply();
    else {
      String val = data[0].replace("|", " ") + "|" + data[1] + "|" + (data[2] == null ? "" : data[2]);
      sp.edit().putString("dock_slot_" + slot, val).apply();
    }
    rebuildRailSlots();
  }

  private String[] getRailSlotApp(int customIdx) {
    String raw = sp.getString("rail_slot_app_" + customIdx, null);
    if (raw != null && !raw.isEmpty()) {
      String[] p = raw.split("\\|", -1);
      if (p.length >= 2 && !p[1].isEmpty()) {
        return new String[]{p[0], p[1], p.length > 2 && !p[2].isEmpty() ? p[2] : null};
      }
    }
    return null;
  }

  private void saveRailSlotApp(int customIdx, String[] data) {
    SharedPreferences.Editor ed = sp.edit();
    if (data == null) {
      ed.remove("rail_slot_app_" + customIdx);
      railCustomModes[customIdx] = DEFAULT_CUSTOM_SLOTS[customIdx];
      ed.putString("rail_slot_" + customIdx, railCustomModes[customIdx]);
    } else {
      String val = data[0].replace("|", " ") + "|" + data[1] + "|" + (data[2] == null ? "" : data[2]);
      ed.putString("rail_slot_app_" + customIdx, val);
      railCustomModes[customIdx] = SLOT_APP;
      ed.putString("rail_slot_" + customIdx, SLOT_APP);
    }
    ed.apply();
    rebuildRailSlots();
  }

  private int railWidthForCount(int count) {
    if (count <= 5) return dp(76);
    if (count == 6) return dp(74);
    return dp(72);
  }

  private int[] activeRailItems() {
    if (railCount <= 5) {
      return new int[]{ITEM_NAVI, ITEM_CUSTOM_0, ITEM_HOME, ITEM_APPS, ITEM_SETTINGS};
    }
    if (railCount == 6) {
      return new int[]{ITEM_NAVI, ITEM_CUSTOM_0, ITEM_HOME, ITEM_APPS, ITEM_CUSTOM_1, ITEM_SETTINGS};
    }
    return new int[]{ITEM_NAVI, ITEM_CUSTOM_0, ITEM_HOME, ITEM_APPS, ITEM_CUSTOM_1, ITEM_CUSTOM_2, ITEM_SETTINGS};
  }

  private int customIndexForItem(int item) {
    return (item >= ITEM_CUSTOM_0 && item <= ITEM_CUSTOM_2) ? (item - ITEM_CUSTOM_0) : -1;
  }

  private int railSlotGlyph(int customIdx) {
    String mode = railCustomModes[customIdx];
    if (SLOT_FM.equals(mode)) return Icons.RADIO;
    if (SLOT_TRIPS.equals(mode)) return Icons.HISTORY;
    if (SLOT_APP.equals(mode)) return Icons.APPS;
    return Icons.BT;
  }

  private int currentActiveRailItem() {
    if (drawerOverlay != null) return ITEM_APPS;
    if (settingsOverlay != null) return ITEM_SETTINGS;
    if (historyOverlay != null) {
      int visibleCustom = railCount - 4;
      for (int i = 0; i < visibleCustom && i < 3; i++) {
        if (SLOT_TRIPS.equals(railCustomModes[i])) return ITEM_CUSTOM_0 + i;
      }
      return -1;
    }
    return ITEM_HOME;
  }

  private void openBluetoothApp() {
    closeAllOverlays();
    String[] assigned = findAutoPackage(1);
    if (assigned != null && openApp(assigned[1], assigned[2])) return;
    startSafe(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
  }

  private void openFmRadioApp() {
    closeAllOverlays();
    String[] assigned = findAutoPackage(3);
    if (assigned != null && openApp(assigned[1], assigned[2])) return;
    Toast.makeText(this, R.string.fm_not_installed, Toast.LENGTH_SHORT).show();
  }

  private void rebuildRailSlots() {
    if (railSlotsCol == null) return;
    if (railPanel != null && railPanel.getLayoutParams() != null) {
      int rw = railWidthForCount(railCount);
      ViewGroup.LayoutParams rlp = railPanel.getLayoutParams();
      if (rlp.width != rw) {
        rlp.width = rw;
        railPanel.setLayoutParams(rlp);
      }
    }
    activeRailItem = currentActiveRailItem();
    railSlotsCol.removeAllViews();
    final int[] items = activeRailItems();
    final int count = items.length;
    railGlows = new View[count];
    railBtns = new FrameLayout[count];
    railIconViews = new ImageView[count];
    railItemIds = new int[count];
    railIsCustom = new boolean[count];
    final int glowSize = count <= 5 ? dp(62) : (count == 6 ? dp(56) : dp(50));
    final int btnSize = count <= 5 ? dp(58) : (count == 6 ? dp(52) : dp(46));
    final int glyphPad = count <= 5 ? dp(10) : (count == 6 ? dp(10) : dp(9));
    final int customPad = count <= 5 ? dp(7) : (count == 6 ? dp(8) : dp(7));
    final boolean onHome = (drawerOverlay == null && settingsOverlay == null && historyOverlay == null);
    for (int i = 0; i < count; i++) {
      final int item = items[i];
      final int customIdx = customIndexForItem(item);
      final int glyph;
      if (item == ITEM_NAVI) glyph = Icons.NAVI;
      else if (item == ITEM_HOME) glyph = Icons.HOME;
      else if (item == ITEM_APPS) glyph = Icons.APPS;
      else if (item == ITEM_SETTINGS) glyph = Icons.SETTINGS;
      else glyph = railSlotGlyph(customIdx);

      FrameLayout cell = new FrameLayout(this);
      cell.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1));

      final boolean isSelected = (item == activeRailItem);
      final String[] customApp = (customIdx >= 0 && SLOT_APP.equals(railCustomModes[customIdx]))
          ? getRailSlotApp(customIdx) : null;
      final boolean isCustomIcon = (customApp != null);

      // Soft diffused radial glow behind icon (cached shader, no allocation in onDraw)
      final View glowBg = new View(this) {
        final android.graphics.Paint gp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        float gcx, gcy, gr;
        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
          gcx = w * 0.5f; gcy = h * 0.5f;
          gr = Math.min(gcx, gcy);
          gp.setShader(gr > 1f ? new RadialGradient(gcx, gcy, gr,
              new int[]{0x6638BDF8, 0x2438BDF8, 0x0038BDF8},
              new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP) : null);
        }
        @Override protected void onDraw(Canvas c) {
          if (gr > 1f) c.drawCircle(gcx, gcy, gr, gp);
        }
      };
      glowBg.setVisibility(isSelected ? View.VISIBLE : View.INVISIBLE);
      cell.addView(glowBg, new FrameLayout.LayoutParams(glowSize, glowSize, Gravity.CENTER));

      final FrameLayout btn = new FrameLayout(this);
      btn.setLayoutParams(new FrameLayout.LayoutParams(btnSize, btnSize, Gravity.CENTER));
      cell.addView(btn);

      final ImageView iv = new ImageView(this);
      iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
      int pad = isCustomIcon ? customPad : glyphPad;
      iv.setPadding(pad, pad, pad, pad);

      final int idleTint = (activeRailItem < 0) ? 0xD8FFFFFF : (onHome ? 0x7AFFFFFF : 0x58FFFFFF);
      final int activeTint = 0xFFFFFFFF;
      final int baseTint = isSelected ? activeTint : idleTint;

      if (isCustomIcon) {
        Drawable ic = loadAppIcon(customApp[1], customApp[2]);
        iv.setImageDrawable(ic != null ? ic : Icons.of(glyph, baseTint));
      } else {
        iv.setImageDrawable(Icons.of(glyph, baseTint));
      }
      btn.addView(iv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
      btn.setScaleX(isSelected ? 1.18f : 1.0f);
      btn.setScaleY(isSelected ? 1.18f : 1.0f);

      railGlows[i] = glowBg;
      railBtns[i] = btn;
      railIconViews[i] = iv;
      railItemIds[i] = item;
      railIsCustom[i] = isCustomIcon;

      btn.setOnTouchListener((v, e) -> {
        boolean selectedNow = (item == activeRailItem);
        boolean homeNow = (drawerOverlay == null && settingsOverlay == null && historyOverlay == null);
        int idleNow = (activeRailItem < 0) ? 0xD8FFFFFF : (homeNow ? 0x7AFFFFFF : 0x58FFFFFF);
        int baseNow = selectedNow ? activeTint : idleNow;
        switch (e.getActionMasked()) {
          case MotionEvent.ACTION_DOWN:
            v.animate().scaleX(1.24f).scaleY(1.24f).setDuration(90).start();
            glowBg.setVisibility(View.VISIBLE);
            if (!isCustomIcon && iv.getDrawable() instanceof Icons.Glyph) {
              ((Icons.Glyph) iv.getDrawable()).setColor(activeTint);
            }
            break;
          case MotionEvent.ACTION_UP:
          case MotionEvent.ACTION_CANCEL:
            float settle = selectedNow ? 1.18f : 1.0f;
            v.animate().scaleX(settle).scaleY(settle).setDuration(140).start();
            if (!selectedNow) glowBg.setVisibility(View.INVISIBLE);
            if (!isCustomIcon && iv.getDrawable() instanceof Icons.Glyph) {
              ((Icons.Glyph) iv.getDrawable()).setColor(baseNow);
            }
            break;
        }
        return false;
      });

      btn.setOnClickListener(v -> onRailItemClick(item));
      if (item == ITEM_NAVI) {
        btn.setOnLongClickListener(v -> { showNavAppPickerDialog(); return true; });
      } else if (customIdx >= 0) {
        btn.setOnLongClickListener(v -> { showRailSlotPickerDialog(customIdx); return true; });
      }
      railSlotsCol.addView(cell);
    }
  }

  private void updateRailSelection() {
    activeRailItem = currentActiveRailItem();
    boolean onHome = (drawerOverlay == null && settingsOverlay == null && historyOverlay == null);
    int idleTint = (activeRailItem < 0) ? 0xD8FFFFFF : (onHome ? 0x7AFFFFFF : 0x58FFFFFF);
    int activeTint = 0xFFFFFFFF;
    for (int i = 0; i < railBtns.length; i++) {
      boolean sel = (railItemIds[i] == activeRailItem);
      if (railGlows[i] != null) railGlows[i].setVisibility(sel ? View.VISIBLE : View.INVISIBLE);
      if (railBtns[i] != null) {
        railBtns[i].setScaleX(sel ? 1.18f : 1.0f);
        railBtns[i].setScaleY(sel ? 1.18f : 1.0f);
      }
      if (!railIsCustom[i] && railIconViews[i] != null && railIconViews[i].getDrawable() instanceof Icons.Glyph) {
        ((Icons.Glyph) railIconViews[i].getDrawable()).setColor(sel ? activeTint : idleTint);
      }
    }
  }

  private void closeAllOverlays() {
    closeDrawer();
    closeSettings();
    closeHistory();
  }

  private boolean hasAnyOverlay() {
    return drawerOverlay != null || settingsOverlay != null || historyOverlay != null;
  }

  private void attachOverlay(View overlay, boolean hadOtherOverlay) {
    contentArea.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
    if (!hadOtherOverlay) {
      overlay.setAlpha(0f);
      overlay.animate().alpha(1f).setDuration(130).start();
    }
  }

  private void onRailItemClick(int item) {
    if (item == ITEM_HOME) {
      closeAllOverlays();
      return;
    }
    if (item == ITEM_APPS) {
      if (drawerOverlay != null) { closeAllOverlays(); return; }
      openDrawer(-1);
      closeSettings();
      closeHistory();
      return;
    }
    if (item == ITEM_SETTINGS) {
      if (settingsOverlay != null) { closeAllOverlays(); return; }
      openSettings();
      closeDrawer();
      closeHistory();
      return;
    }
    if (item == ITEM_NAVI) {
      closeAllOverlays();
      String[] assigned = getDockAssignment(0);
      if (assigned != null && openApp(assigned[1], assigned[2])) return;
      showNavAppPickerDialog();
      return;
    }
    int customIdx = customIndexForItem(item);
    if (customIdx >= 0) {
      String mode = railCustomModes[customIdx];
      if (SLOT_BT.equals(mode)) { openBluetoothApp(); return; }
      if (SLOT_FM.equals(mode)) { openFmRadioApp(); return; }
      if (SLOT_TRIPS.equals(mode)) {
        if (historyOverlay != null) { closeAllOverlays(); return; }
        openHistory();
        closeDrawer();
        closeSettings();
        return;
      }
      closeAllOverlays();
      String[] app = getRailSlotApp(customIdx);
      if (app != null && openApp(app[1], app[2])) return;
      showRailSlotPickerDialog(customIdx);
    }
  }

  // ---------- 2. Center Open Stage ----------

  private FrameLayout buildCenterStage() {
    FrameLayout stage = new FrameLayout(this);
    stage.setBackgroundColor(Color.TRANSPARENT);

    carStage = new YarisStageView(this);
    carStage.setPalette(pal);
    carStage.setGaugeConfig(speedLimit, mph);
    carStage.setOnClickListener(v -> { if (demoModeEnabled) cycleDemoSpeed(); });
    carStage.setOnLongClickListener(v -> { showEditCarDialog(); return true; });
    stage.addView(carStage, new FrameLayout.LayoutParams(-1, -1));

    // Top-left RECORRIDO + Top-right VEL. MÁX (same font & size on both sides + small units)
    boolean compact = isCompactHeight();
    float statValSp = compact ? 12.5f : 14f;
    float statUnitSp = compact ? 8.5f : 9.5f;

    LinearLayout distBox = new LinearLayout(this);
    distBox.setOrientation(LinearLayout.VERTICAL);
    distBox.setGravity(Gravity.START);
    distBox.setOnClickListener(v -> showEditOdometerDialog());

    stageDistLabel = mkText(10, pal.textMuted, ThemePalette.fontMono);
    stageDistLabel.setIncludeFontPadding(false);
    stageDistLabel.setLetterSpacing(0.14f);
    stageDistLabel.setText(R.string.stage_dist_label);
    distBox.addView(stageDistLabel);

    LinearLayout distRow = new LinearLayout(this);
    distRow.setOrientation(LinearLayout.HORIZONTAL);
    distRow.setGravity(Gravity.BOTTOM | Gravity.START);
    distRow.setPadding(0, dp(2), 0, 0);

    stageDistVal = mkText(statValSp, pal.textPrimary, ThemePalette.fontDisplay);
    stageDistVal.setIncludeFontPadding(false);
    stageDistVal.setSingleLine(true);
    stageDistVal.setText("0.0");
    distRow.addView(stageDistVal);

    stageDistUnit = mkText(statUnitSp, pal.textSecondary, ThemePalette.fontMono);
    stageDistUnit.setIncludeFontPadding(false);
    stageDistUnit.setSingleLine(true);
    stageDistUnit.setPadding(dp(3), 0, 0, dp(1));
    stageDistUnit.setText("km");
    distRow.addView(stageDistUnit);
    distBox.addView(distRow);

    FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
    dlp.leftMargin = dp(12);
    dlp.topMargin = dp(12);
    stage.addView(distBox, dlp);

    LinearLayout maxBox = new LinearLayout(this);
    maxBox.setOrientation(LinearLayout.VERTICAL);
    maxBox.setGravity(Gravity.END);
    maxBox.setOnClickListener(v -> showMaxSpeedDialog());

    stageMaxLabel = mkText(10, pal.textMuted, ThemePalette.fontMono);
    stageMaxLabel.setIncludeFontPadding(false);
    stageMaxLabel.setLetterSpacing(0.14f);
    stageMaxLabel.setGravity(Gravity.END);
    stageMaxLabel.setText(R.string.stage_max_label);
    maxBox.addView(stageMaxLabel);

    LinearLayout maxRow = new LinearLayout(this);
    maxRow.setOrientation(LinearLayout.HORIZONTAL);
    maxRow.setGravity(Gravity.BOTTOM | Gravity.END);
    maxRow.setPadding(0, dp(2), 0, 0);

    stageMaxVal = mkText(statValSp, pal.textPrimary, ThemePalette.fontDisplay);
    stageMaxVal.setIncludeFontPadding(false);
    stageMaxVal.setSingleLine(true);
    stageMaxVal.setGravity(Gravity.END);
    stageMaxVal.setText("0.0");
    maxRow.addView(stageMaxVal);

    stageMaxUnit = mkText(statUnitSp, pal.textSecondary, ThemePalette.fontMono);
    stageMaxUnit.setIncludeFontPadding(false);
    stageMaxUnit.setSingleLine(true);
    stageMaxUnit.setPadding(dp(3), 0, 0, dp(1));
    stageMaxUnit.setText("km/h");
    maxRow.addView(stageMaxUnit);
    maxBox.addView(maxRow);

    FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
    mlp.rightMargin = dp(12);
    mlp.topMargin = dp(12);
    stage.addView(maxBox, mlp);

    // Bottom frameless strip: Vehicle name left + VIAJE › button right
    LinearLayout foot = new LinearLayout(this);
    foot.setOrientation(LinearLayout.HORIZONTAL);
    foot.setGravity(Gravity.CENTER_VERTICAL);
    foot.setPadding(dp(14), dp(6), dp(14), dp(8));

    stageCarTitle = mkText(13, pal.textSecondary, ThemePalette.fontDisplay);
    stageCarTitle.setSingleLine(true);
    stageCarTitle.setOnClickListener(v -> showEditCarDialog());
    foot.addView(stageCarTitle, new LinearLayout.LayoutParams(0, -2, 1));

    stageTripBtn = mkText(13, pal.textSecondary, ThemePalette.fontDisplay);
    stageTripBtn.setPadding(dp(10), dp(4), dp(4), dp(4));
    stageTripBtn.setText(R.string.stage_trip_btn);
    stageTripBtn.setOnClickListener(v -> openHistory());
    foot.addView(stageTripBtn, new LinearLayout.LayoutParams(-2, -2));

    stage.addView(foot, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
    foot.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
        carStage.setFooterHeight(bottom - top));
    refreshCarInfoText();

    return stage;
  }

  // ---------- 3. Right Separated Cards (Status Bar + Optional FM Card + Blurred Music Card) ----------

  private LinearLayout buildRightPanel() {
    boolean compact = isCompactHeight();
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    col.setPadding(dp(4), dp(6), dp(12), dp(8));

    // --- 1. Slim Single-Row Top Status Bar (Larger Icons Left, Date Left of Clock Right) ---
    LinearLayout topBar = new LinearLayout(this);
    topBar.setOrientation(LinearLayout.HORIZONTAL);
    topBar.setGravity(Gravity.CENTER_VERTICAL);
    topBar.setPadding(dp(2), 0, dp(2), dp(2));

    LinearLayout iconsLeft = new LinearLayout(this);
    iconsLeft.setOrientation(LinearLayout.HORIZONTAL);
    iconsLeft.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);

    statusGps = addMiniIcon(iconsLeft, Icons.GPS, v -> {
      String msg = gpsFix ? getString(R.string.gps_locked, satUsed) : getString(R.string.gps_searching);
      Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    });
    statusWifi = addMiniIcon(iconsLeft, Icons.WIFI, v -> startSafe(new Intent(Settings.ACTION_WIFI_SETTINGS)));
    statusBt = addMiniIcon(iconsLeft, Icons.BT, v -> openBluetoothApp());

    weatherChip = mkText(11, pal.textPrimary, ThemePalette.fontMono);
    weatherChip.setPadding(dp(6), 0, dp(4), 0);
    weatherChip.setVisibility(View.GONE);
    iconsLeft.addView(weatherChip);
    topBar.addView(iconsLeft, new LinearLayout.LayoutParams(-2, -2));

    statusDate = mkText(10.5f, pal.textSecondary, ThemePalette.fontMono);
    statusDate.setIncludeFontPadding(false);
    statusDate.setSingleLine(true);
    statusDate.setEllipsize(TextUtils.TruncateAt.END);
    statusDate.setGravity(Gravity.CENTER);
    statusDate.setPadding(dp(4), dp(2), dp(6), 0);
    topBar.addView(statusDate, new LinearLayout.LayoutParams(0, -2, 1));

    LinearLayout clockPair = new LinearLayout(this);
    clockPair.setOrientation(LinearLayout.HORIZONTAL);
    clockPair.setGravity(Gravity.BOTTOM | Gravity.END);

    statusClock = mkText(compact ? 21 : 25, 0xFFFFFFFF, ThemePalette.fontDisplay);
    statusClock.setIncludeFontPadding(false);
    statusClock.setSingleLine(true);
    clockPair.addView(statusClock, new LinearLayout.LayoutParams(-2, -2));

    statusAmPm = mkText(8, pal.textSecondary, ThemePalette.fontMono);
    statusAmPm.setIncludeFontPadding(false);
    statusAmPm.setSingleLine(true);
    statusAmPm.setPadding(dp(2), 0, 0, dp(2));
    clockPair.addView(statusAmPm, new LinearLayout.LayoutParams(-2, -2));

    topBar.addView(clockPair, new LinearLayout.LayoutParams(-2, -2));

    col.addView(topBar, new LinearLayout.LayoutParams(-1, dp(34)));

    // --- 2. Separate FM Radio Card (can be hidden in Settings) ---
    fmCard = new LinearLayout(this);
    fmCard.setOrientation(LinearLayout.VERTICAL);
    fmCard.setPadding(dp(16), dp(9), dp(14), dp(8));
    fmCard.setBackground(pal.unifiedPanel(dp(18)));
    fmCard.setOnClickListener(v -> openFmRadioApp());
    fmCard.setVisibility(showFmCard ? View.VISIBLE : View.GONE);

    fmDial = new FmDialView(this);
    fmDial.setPalette(pal);
    fmDial.setFrequency(fmFreq);
    fmCard.addView(fmDial, new LinearLayout.LayoutParams(-1, dp(15)));

    LinearLayout fmRow = new LinearLayout(this);
    fmRow.setOrientation(LinearLayout.HORIZONTAL);
    fmRow.setGravity(Gravity.CENTER_VERTICAL);
    fmRow.setPadding(0, dp(4), 0, 0);

    fmLabel = mkText(11, pal.textSecondary, ThemePalette.fontMono);
    fmLabel.setText("FM");
    fmRow.addView(fmLabel);

    fmFreqText = mkText(compact ? 18 : 22, pal.textPrimary, ThemePalette.fontDisplay);
    fmFreqText.setPadding(dp(10), 0, dp(6), 0);
    fmFreqText.setText(String.format(Locale.US, "%.1f", fmFreq));
    fmRow.addView(fmFreqText);

    fmUnit = mkText(11, pal.textMuted, ThemePalette.fontMono);
    fmUnit.setText("MHz");
    fmRow.addView(fmUnit, new LinearLayout.LayoutParams(0, -2, 1));

    ImageView fPrev = addFramelessBtn(fmRow, Icons.PREV, dp(32), v -> stepFm(-0.2f));
    ImageView fNext = addFramelessBtn(fmRow, Icons.NEXT, dp(32), v -> stepFm(0.2f));
    ((LinearLayout.LayoutParams) fNext.getLayoutParams()).leftMargin = dp(4);
    fmCard.addView(fmRow);

    LinearLayout.LayoutParams fmlp = new LinearLayout.LayoutParams(-1, -2);
    fmlp.topMargin = dp(4);
    col.addView(fmCard, fmlp);

    // --- 3. Separate Expressive Music Player Card (with single frosted pill around |< (||) >|) ---
    mediaCardRoot = new FrameLayout(this);
    mediaCardRoot.setBackground(pal.unifiedPanel(dp(22)));
    clipRounded(mediaCardRoot, dp(22));

    mediaBgBlur = new ImageView(this);
    mediaBgBlur.setScaleType(ImageView.ScaleType.CENTER_CROP);
    mediaCardRoot.addView(mediaBgBlur, new FrameLayout.LayoutParams(-1, -1));

    mediaScrim = new View(this);
    mediaScrim.setBackgroundColor(pal.night ? 0xC40B0C10 : 0xB4081836);
    mediaCardRoot.addView(mediaScrim, new FrameLayout.LayoutParams(-1, -1));

    View borderFrame = new View(this);
    mediaBorder = new GradientDrawable();
    mediaBorder.setColor(Color.TRANSPARENT);
    mediaBorder.setCornerRadius(dp(22));
    mediaBorder.setStroke(dp(1), pal.hairline);
    borderFrame.setBackground(mediaBorder);
    mediaCardRoot.addView(borderFrame, new FrameLayout.LayoutParams(-1, -1));

    LinearLayout mCol = new LinearLayout(this);
    mCol.setOrientation(LinearLayout.VERTICAL);
    mCol.setPadding(dp(14), dp(10), dp(14), dp(10));
    mediaCardRoot.addView(mCol, new FrameLayout.LayoutParams(-1, -1));

    mediaBadge = mkText(10, pal.textSecondary, ThemePalette.fontMono);
    mediaBadge.setLetterSpacing(0.14f);
    mediaBadge.setSingleLine(true);
    mediaBadge.setEllipsize(TextUtils.TruncateAt.END);
    mediaBadge.setText(R.string.media_music);
    mCol.addView(mediaBadge);

    LinearLayout trackRow = new LinearLayout(this);
    trackRow.setOrientation(LinearLayout.HORIZONTAL);
    trackRow.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout.LayoutParams trlp = new LinearLayout.LayoutParams(-1, -2);
    trlp.topMargin = dp(compact ? 10 : 14);
    trlp.bottomMargin = dp(compact ? 22 : 28);

    int artSize = mediaArtSizePx();
    mediaArt = new ImageView(this);
    mediaArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
    mediaArt.setBackground(pal.flatCard(dp(14), pal.surfaceElevated));
    clipRounded(mediaArt, dp(14));
    mediaArt.setPadding(dp(20), dp(20), dp(20), dp(20));
    mediaArt.setImageDrawable(Icons.of(Icons.NOTE, pal.textMuted));
    mediaArt.setOnClickListener(v -> openActiveMediaApp());
    trackRow.addView(mediaArt, new LinearLayout.LayoutParams(artSize, artSize));

    LinearLayout meta = new LinearLayout(this);
    meta.setOrientation(LinearLayout.VERTICAL);
    meta.setPadding(dp(14), 0, 0, 0);
    meta.setOnClickListener(v -> openActiveMediaApp());

    mediaTitle = mkText(compact ? 20 : 24, pal.textPrimary, ThemePalette.fontBold);
    mediaTitle.setMaxLines(2);
    mediaTitle.setEllipsize(TextUtils.TruncateAt.END);
    mediaTitle.setText(R.string.media_nothing);
    meta.addView(mediaTitle);

    mediaArtist = mkText(compact ? 14 : 17, pal.textSecondary, ThemePalette.fontMedium);
    mediaArtist.setSingleLine(true);
    mediaArtist.setEllipsize(TextUtils.TruncateAt.END);
    mediaArtist.setPadding(0, dp(3), 0, 0);
    mediaArtist.setText(R.string.media_tap_open);
    meta.addView(mediaArtist);

    trackRow.addView(meta, new LinearLayout.LayoutParams(0, -2, 1));
    mCol.addView(trackRow, trlp);

    mediaWave = new WavyProgressView(this);
    updateMediaWaveColors();
    mediaWave.setOnSeekListener(new WavyProgressView.OnSeekListener() {
      @Override public void onScrub(float frac) {
        long dur = activeMediaDurationMs();
        if (dur > 0) mediaPos.setText(formatClockMs(Math.round(dur * frac)));
      }
      @Override public void onSeekCommit(float frac) {
        if (mediaCtl != null) {
          MediaMetadata md = mediaCtl.getMetadata();
          long dur = md == null ? 0L : md.getLong(MediaMetadata.METADATA_KEY_DURATION);
          if (dur > 0) mediaCtl.getTransportControls().seekTo(Math.round(dur * frac));
          return;
        }
        LocalTrack lt = currentLocalTrack();
        if (lt != null && localPlayer != null && lt.durationMs > 0) {
          try {
            localPlayer.seekTo(Math.round(lt.durationMs * frac));
            updateMediaProgress();
          } catch (Exception ignored) {}
        }
      }
    });
    mCol.addView(mediaWave, new LinearLayout.LayoutParams(-1, dp(26)));

    LinearLayout times = new LinearLayout(this);
    times.setOrientation(LinearLayout.HORIZONTAL);
    mediaPos = mkText(10, pal.textMuted, ThemePalette.fontMono);
    mediaPos.setText("0:00");
    mediaDur = mkText(10, pal.textMuted, ThemePalette.fontMono);
    mediaDur.setGravity(Gravity.END);
    mediaDur.setText("0:00");
    times.addView(mediaPos, new LinearLayout.LayoutParams(0, -2, 1));
    times.addView(mediaDur, new LinearLayout.LayoutParams(0, -2, 1));
    mCol.addView(times);

    // Enlarged transport buttons directly on the music card (NO island/pill behind them)
    LinearLayout ctrlRow = new LinearLayout(this);
    ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
    ctrlRow.setGravity(Gravity.CENTER);

    btnPrev = addFramelessBtn(ctrlRow, Icons.PREV, dp(64), v -> sendMediaAction(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
    btnPrev.setPadding(dp(9), dp(9), dp(9), dp(9));
    btnPlay = addFramelessBtn(ctrlRow, Icons.PLAY, dp(78), v -> sendMediaAction(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
    btnPlay.setPadding(dp(7), dp(7), dp(7), dp(7));
    ((LinearLayout.LayoutParams) btnPlay.getLayoutParams()).leftMargin = dp(28);
    ((LinearLayout.LayoutParams) btnPlay.getLayoutParams()).rightMargin = dp(28);
    btnNext = addFramelessBtn(ctrlRow, Icons.NEXT, dp(64), v -> sendMediaAction(KeyEvent.KEYCODE_MEDIA_NEXT));
    btnNext.setPadding(dp(9), dp(9), dp(9), dp(9));

    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, 0, 1);
    clp.topMargin = dp(2);
    mCol.addView(ctrlRow, clp);

    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, 0, 1);
    mlp.topMargin = dp(8);
    col.addView(mediaCardRoot, mlp);

    return col;
  }

  private int mediaArtSizePx() {
    boolean compact = isCompactHeight();
    return dp(showFmCard ? (compact ? 94 : 122) : (compact ? 118 : 148));
  }

  private void stepFm(float delta) {
    fmFreq = Math.round((fmFreq + delta) * 10f) / 10f;
    if (fmFreq < 87.5f) fmFreq = 108.0f;
    if (fmFreq > 108.0f) fmFreq = 87.5f;
    sp.edit().putFloat("fm_freq", fmFreq).apply();
    if (fmDial != null) fmDial.setFrequency(fmFreq);
    if (fmFreqText != null) fmFreqText.setText(String.format(Locale.US, "%.1f", fmFreq));
  }

  private ImageView addMiniIcon(LinearLayout parent, int glyph, View.OnClickListener click) {
    ImageView iv = new ImageView(this);
    iv.setImageDrawable(Icons.of(glyph, pal.textSecondary));
    iv.setPadding(dp(4), dp(4), dp(4), dp(4));
    iv.setBackground(pal.pressable(Color.TRANSPARENT, Color.TRANSPARENT, dp(10), 0));
    iv.setOnClickListener(click);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(30));
    lp.leftMargin = dp(2);
    lp.rightMargin = dp(2);
    parent.addView(iv, lp);
    return iv;
  }

  private ImageView addFramelessBtn(LinearLayout parent, int glyph, int sizePx, View.OnClickListener click) {
    ImageView iv = new ImageView(this);
    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
    int pad = sizePx / 4;
    iv.setPadding(pad, pad, pad, pad);
    iv.setBackground(pal.pressable(Color.TRANSPARENT, Color.TRANSPARENT, sizePx / 2f, 0));
    iv.setImageDrawable(Icons.of(glyph, pal.textPrimary));
    iv.setOnClickListener(click);
    parent.addView(iv, new LinearLayout.LayoutParams(sizePx, sizePx));
    return iv;
  }

  // ---------- Car Bitmaps ----------

  private void loadCarBitmaps() {
    int request = ++carArtRequest;
    Bitmap loadedDriving = drivingBmp;
    bgExec.execute(() -> {
      android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
      File custom = new File(getFilesDir(), CAR_PHOTO_FILE);
      Bitmap customPhoto = custom.isFile() ? BitmapFactory.decodeFile(custom.getPath()) : null;
      Bitmap parked = customPhoto != null ? customPhoto : BitmapFactory.decodeResource(getResources(), R.drawable.yaris_parked);
      Bitmap reflection = customPhoto != null ? YarisStageView.makeCustomMirror(customPhoto)
          : BitmapFactory.decodeResource(getResources(), R.drawable.yaris_parked_reflection);
      Bitmap driving = loadedDriving != null ? loadedDriving : BitmapFactory.decodeResource(getResources(), R.drawable.yaris_driving);
      if (parked != null) parked.prepareToDraw();
      if (reflection != null) reflection.prepareToDraw();
      if (loadedDriving == null && driving != null) driving.prepareToDraw();
      ui.post(() -> {
        if (request != carArtRequest || isDestroyed()) {
          recycleCarBitmap(parked);
          recycleCarBitmap(reflection);
          if (loadedDriving == null) recycleCarBitmap(driving);
          return;
        }
        drivingBmp = driving;
        // A recorded drawing layer may still hold the previous images.
        if (carStage != null) carStage.setBitmaps(parked, reflection, driving, customPhoto != null);
      });
    });
  }

  private static void recycleCarBitmap(Bitmap bitmap) {
    if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
  }

  private void refreshCarInfoText() {
    if (stageCarTitle == null) return;
    String n = sp.getString("car_name", "").trim();
    stageCarTitle.setText((n.isEmpty() ? getString(R.string.car_default_name) : n).toUpperCase(Locale.getDefault()));
  }

  // ---------- Clock, Status & Optional Weather ----------

  private void updateClockAndDate() {
    Date now = new Date();
    boolean is24 = DateFormat.is24HourFormat(this);
    if (statusClock != null) {
      statusClock.setText(new SimpleDateFormat(is24 ? "HH:mm" : "hh:mm", Locale.getDefault()).format(now));
    }
    if (statusAmPm != null) {
      if (is24) {
        statusAmPm.setVisibility(View.GONE);
      } else {
        statusAmPm.setVisibility(View.VISIBLE);
        int amPm = Calendar.getInstance().get(Calendar.AM_PM);
        statusAmPm.setText(amPm == Calendar.AM ? "AM" : "PM");
      }
    }
    if (statusDate != null) {
      String pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM");
      String formatted = new SimpleDateFormat(pattern, Locale.getDefault()).format(now);
      if (!formatted.isEmpty()) {
        formatted = Character.toUpperCase(formatted.charAt(0)) + formatted.substring(1);
      }
      statusDate.setText(formatted.toUpperCase(Locale.getDefault()));
    }
  }

  private void updateConnectionIcons() {
    int vis = showConnIcons ? View.VISIBLE : View.GONE;
    updateGpsIcon();
    if (statusWifi != null) {
      statusWifi.setVisibility(vis);
      boolean on = isWifiConnected();
      statusWifi.setImageDrawable(Icons.of(Icons.WIFI, on ? pal.textPrimary : pal.textMuted));
      statusWifi.setAlpha(on ? 1f : 0.45f);
    }
    if (statusBt != null) {
      statusBt.setVisibility(vis);
      boolean on = isBluetoothConnected();
      statusBt.setImageDrawable(Icons.of(Icons.BT, on ? pal.textPrimary : pal.textMuted));
      statusBt.setAlpha(on ? 1f : 0.45f);
    }
    if (weatherChip != null) {
      if (showWeather && cachedWeather != null) {
        weatherChip.setText(cachedWeather);
        weatherChip.setVisibility(View.VISIBLE);
      } else {
        weatherChip.setVisibility(View.GONE);
      }
    }
  }

  private void updateGpsIcon() {
    if (statusGps == null) return;
    statusGps.setVisibility(showConnIcons ? View.VISIBLE : View.GONE);
    int color = gpsFix ? pal.ok : pal.textMuted;
    statusGps.setAlpha(gpsFix ? 1f : 0.45f);
    if (color != gpsIconColor) {
      gpsIconColor = color;
      statusGps.setImageDrawable(Icons.of(Icons.GPS, color));
    }
  }

  @SuppressWarnings("deprecation")
  private boolean isWifiConnected() {
    try {
      ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
      NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
      return ni != null && ni.isConnected() && ni.getType() == ConnectivityManager.TYPE_WIFI;
    } catch (Exception e) { return false; }
  }

  @SuppressWarnings("deprecation")
  private boolean hasInternetConnection() {
    try {
      ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
      NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
      return ni != null && ni.isConnected();
    } catch (Exception e) { return false; }
  }

  @SuppressWarnings("MissingPermission")
  private boolean isBluetoothConnected() {
    try {
      AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
      if (am != null && am.isBluetoothA2dpOn()) return true;
      if (Build.VERSION.SDK_INT >= 31
          && checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != PackageManager.PERMISSION_GRANTED) {
        return false;
      }
      BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
      BluetoothAdapter a = bm == null ? BluetoothAdapter.getDefaultAdapter() : bm.getAdapter();
      if (a == null || !a.isEnabled()) return false;
      return a.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothAdapter.STATE_CONNECTED
          || a.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothAdapter.STATE_CONNECTED;
    } catch (Exception e) { return false; }
  }

  private void maybeFetchWeather() {
    if (!showWeather || lastLoc == null || fetchingWeather) return;
    long now = System.currentTimeMillis();
    if (now - lastWeatherAt < 30 * 60_000L && cachedWeather != null) return;
    if (!hasInternetConnection()) return;
    fetchingWeather = true;
    lastWeatherAt = now;
    final double lat = lastLoc.getLatitude(), lon = lastLoc.getLongitude();
    bgExec.execute(() -> {
      HttpURLConnection c = null;
      try {
        String u = String.format(Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m", lat, lon);
        c = (HttpURLConnection) new URL(u).openConnection();
        c.setRequestProperty("User-Agent", USER_AGENT);
        c.setConnectTimeout(5000);
        c.setReadTimeout(5000);
        try (Scanner s = new Scanner(c.getInputStream()).useDelimiter("\\A")) {
          if (s.hasNext()) {
            int temp = (int) Math.round(new JSONObject(s.next()).getJSONObject("current").getDouble("temperature_2m"));
            cachedWeather = temp + "°C";
            ui.post(() -> {
              if (isDestroyed() || isFinishing()) return;
              updateConnectionIcons();
            });
          }
        }
      } catch (Exception ignored) {
      } finally {
        if (c != null) c.disconnect();
        fetchingWeather = false;
      }
    });
  }

  // ---------- GPS & Telemetry ----------

  private static float locDtSec(Location older, Location newer) {
    if (older == null || newer == null) return 0f;
    long n1 = older.getElapsedRealtimeNanos();
    long n2 = newer.getElapsedRealtimeNanos();
    if (n1 > 0L && n2 > n1) return (n2 - n1) / 1_000_000_000f;
    return (newer.getTime() - older.getTime()) / 1000f;
  }

  private void saveVehicleStats(boolean immediate) {
    lastOdoSavedAt = System.currentTimeMillis();
    SharedPreferences.Editor ed = sp.edit()
        .putLong("vehicle_odo_m", Double.doubleToRawLongBits(vehicleOdoM))
        .putFloat("vehicle_max_kmh", vehicleMaxKmh);
    if (immediate) ed.commit();
    else ed.apply();
  }

  private final LocationListener locListener = new LocationListener() {
    @Override public void onLocationChanged(Location loc) {
      if (loc == null) return;
      gpsFix = true;
      float instDist = lastLoc != null ? lastLoc.distanceTo(loc) : 0f;
      float instDt = lastLoc != null ? locDtSec(lastLoc, loc) : 0f;
      float speedMps = loc.hasSpeed() ? Math.max(0f, loc.getSpeed()) : (instDt > 0.5f ? instDist / instDt : 0f);
      float kmhF = speedMps * 3.6f;

      boolean statsChanged = false;
      if (loc.getAccuracy() < 35f) {
        if (lastOdoLoc == null) {
          lastOdoLoc = loc;
        } else {
          float odoDist = lastOdoLoc.distanceTo(loc);
          float odoDt = locDtSec(lastOdoLoc, loc);
          if (odoDist >= 5f) {
            if (odoDt > 0f && odoDist < 1200f && (odoDist / odoDt) * 3.6f < 260f) {
              vehicleOdoM += odoDist;
              statsChanged = true;
            }
            lastOdoLoc = loc;
          }
        }
        if (loc.getAccuracy() <= 25f && kmhF > vehicleMaxKmh && kmhF < 260f && (loc.hasSpeed() || instDt >= 1f)) {
          vehicleMaxKmh = kmhF;
          statsChanged = true;
        }
      }
      if (statsChanged && (System.currentTimeMillis() - lastOdoSavedAt >= 15_000L)) {
        saveVehicleStats(false);
      }

      if (trips.recording && loc.getAccuracy() < 35f) {
        Location ref = lastTripLoc != null ? lastTripLoc : lastLoc;
        float tripDist = ref != null ? ref.distanceTo(loc) : 0f;
        float tripDt = ref != null ? locDtSec(ref, loc) : 0f;
        if (lastTripLoc == null) {
          trips.addSample(loc, 0f, 0f, kmhF);
          lastTripLoc = loc;
        } else if (tripDist >= 5f) {
          if (tripDt > 0f && kmhF < 310f) trips.addSample(loc, tripDist, tripDt, kmhF);
          lastTripLoc = loc;
        }
      }
      if (trips.recording && (trips.startPlace == null || trips.startPlace.isEmpty()) && loc.getAccuracy() < 60f) {
        double rLat = trips.startLat != 0d ? trips.startLat : loc.getLatitude();
        double rLon = trips.startLon != 0d ? trips.startLon : loc.getLongitude();
        maybeResolveStartPlace(rLat, rLon);
      }

      lastMps = speedMps;
      lastLoc = loc;
      updateSpeedDisplay();
      updateTelemetryViews();
      updateGpsIcon();
      maybeFetchWeather();
    }
    @Override public void onStatusChanged(String p, int s, Bundle b) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {
      gpsFix = false;
      updateSpeedDisplay();
      updateGpsIcon();
    }
  };

  private final GnssStatus.Callback gnssCb = new GnssStatus.Callback() {
    @Override public void onSatelliteStatusChanged(GnssStatus status) {
      int used = 0;
      for (int i = 0; i < status.getSatelliteCount(); i++) if (status.usedInFix(i)) used++;
      satUsed = used;
      gpsFix = used >= 3 || lastLoc != null;
      updateGpsIcon();
    }
  };

  @SuppressWarnings("MissingPermission")
  private void startLocation() {
    if (lm == null || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
    try {
      // A distance filter can suppress the fresh zero-speed fixes needed to confirm parking.
      lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locListener, Looper.getMainLooper());
      lm.registerGnssStatusCallback(gnssCb);
      Location known = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
      if (known != null && lastLoc == null) lastLoc = known;
    } catch (Exception ignored) {}
  }

  private void stopLocation() {
    if (lm == null) return;
    try { lm.removeUpdates(locListener); } catch (Exception ignored) {}
    try { lm.unregisterGnssStatusCallback(gnssCb); } catch (Exception ignored) {}
  }

  private void cycleDemoSpeed() {
    demoSpeedIdx = (demoSpeedIdx + 1) % DEMO_SPEEDS.length;
    updateSpeedDisplay();
    updateGpsIcon();
  }

  private void updateSpeedDisplay() {
    if (carStage == null) return;
    if (demoModeEnabled && demoSpeedIdx > 0) {
      carStage.setDemoSpeedKmh(DEMO_SPEEDS[demoSpeedIdx]);
      return;
    }
    float kmh = lastMps * 3.6f;
    if (kmh < 2f) kmh = 0f;
    float cameraKmh = gpsFix ? cameraGpsSpeed(lastLoc) : Float.NaN;
    long ageMs = lastLoc == null ? Long.MAX_VALUE
        : (SystemClock.elapsedRealtimeNanos() - lastLoc.getElapsedRealtimeNanos()) / 1_000_000L;
    carStage.setGpsSpeedKmh(kmh, cameraKmh, ageMs);
  }

  private static float cameraGpsSpeed(Location loc) {
    if (loc == null || !loc.hasSpeed() || !loc.hasAccuracy() || !(loc.getAccuracy() <= CAMERA_MAX_POSITION_ERROR_M)) {
      return Float.NaN;
    }
    if (Build.VERSION.SDK_INT >= 26 && loc.hasSpeedAccuracy()
        && !(loc.getSpeedAccuracyMetersPerSecond() <= CAMERA_MAX_SPEED_ERROR_MPS)) return Float.NaN;
    return loc.getSpeed() * 3.6f;
  }

  private void updateTelemetryViews() {
    if (stageMaxVal != null) {
      stageMaxVal.setText(formatSpeedDecimalValue(vehicleMaxKmh));
      stageDistVal.setText(formatOdometerValue(vehicleOdoM));
      if (stageMaxUnit != null) stageMaxUnit.setText(mph ? "mph" : "km/h");
      if (stageDistUnit != null) stageDistUnit.setText(mph ? "mi" : "km");
    }
    if (historyOverlay != null && liveDistV != null) {
      liveDistV.setText(formatDistance(trips.tripM, false));
      liveTimeV.setText(formatDuration(trips.activeDurationMs()));
      liveAvgV.setText(formatSpeed(trips.currentAvgKmh()));
      liveMaxV.setText(formatSpeedDecimal(trips.tripMaxKmh));
      if (liveOriginV != null) {
        boolean hasP = trips.startPlace != null && !trips.startPlace.isEmpty();
        liveOriginV.setText(hasP ? trips.startPlace : getString(R.string.trip_gps_waiting));
        liveOriginV.setTextColor(hasP ? pal.textSecondary : pal.textMuted);
      }
    }
  }

  private String formatSpeed(float kmh) {
    int v = Math.round(mph ? kmh / KM_PER_MI : kmh);
    return v + (mph ? " mph" : " km/h");
  }

  private String formatSpeedDecimalValue(float kmh) {
    float v = Math.max(0f, mph ? kmh / KM_PER_MI : kmh);
    return String.format(Locale.getDefault(), "%.1f", v);
  }

  private String formatSpeedDecimal(float kmh) {
    return formatSpeedDecimalValue(kmh) + (mph ? " mph" : " km/h");
  }

  private String formatOdometerValue(double meters) {
    double v = Math.max(0d, meters) / 1000d / (mph ? KM_PER_MI : 1d);
    if (v < 1000d) return String.format(Locale.getDefault(), "%.1f", v);
    if (v < 100_000d) return String.format(Locale.getDefault(), "%,.1f", v);
    return String.format(Locale.getDefault(), "%,d", Math.round(v));
  }

  private String formatOdometer(double meters) {
    return formatOdometerValue(meters) + (mph ? " mi" : " km");
  }

  private String formatDistance(float meters, boolean isTotal) {
    float v = meters / 1000f / (mph ? KM_PER_MI : 1f);
    String u = mph ? " mi" : " km";
    return v < (isTotal ? 100f : 10f)
        ? String.format(Locale.getDefault(), "%.1f", v) + u
        : String.format(Locale.getDefault(), "%,d", Math.round(v)) + u;
  }

  private String formatDuration(long ms) {
    if (ms > 0L && ms < 60_000L) return (ms / 1000L) + " s";
    long min = ms / 60_000L;
    if (min < 60) return min + " min";
    return (min / 60) + "h " + String.format(Locale.US, "%02d", min % 60) + "m";
  }

  // ---------- Media Session, Bluetooth & Local Audio Fallback ----------

  private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener = this::pickSession;
  private final MediaController.Callback mediaCb = new MediaController.Callback() {
    @Override public void onPlaybackStateChanged(PlaybackState state) {
      if (state != null && state.getState() == PlaybackState.STATE_PLAYING) stopLocalPlayer();
      showMedia();
    }
    @Override public void onMetadataChanged(MediaMetadata metadata) { showMedia(); }
    @Override public void onSessionDestroyed() {
      try {
        pickSession(msm.getActiveSessions(mediaListenerComp));
      } catch (Exception e) {
        bindMediaController(null);
      }
    }
  };

  private boolean isAnyMediaPlaying() {
    PlaybackState ps = mediaCtl == null ? null : mediaCtl.getPlaybackState();
    return (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) || (localPlayer != null && localPlaying);
  }

  private long activeMediaDurationMs() {
    if (mediaCtl != null) {
      MediaMetadata md = mediaCtl.getMetadata();
      return md == null ? 0L : md.getLong(MediaMetadata.METADATA_KEY_DURATION);
    }
    LocalTrack lt = currentLocalTrack();
    return lt == null ? 0L : lt.durationMs;
  }

  private final Runnable mediaProgressTick = new Runnable() {
    @Override public void run() {
      if (!activityResumed || drawerOverlay != null || settingsOverlay != null || historyOverlay != null) return;
      updateMediaProgress();
      if (isAnyMediaPlaying()) {
        ui.postDelayed(this, 1000);
      }
    }
  };

  private final Runnable tripClockTick = new Runnable() {
    @Override public void run() {
      if (historyOverlay == null || !trips.recording) return;
      updateTelemetryViews();
      ui.postDelayed(this, 1000);
    }
  };

  private void startMedia() {
    noMediaAccess = false;
    try {
      msm.addOnActiveSessionsChangedListener(sessionsListener, mediaListenerComp, ui);
      pickSession(msm.getActiveSessions(mediaListenerComp));
    } catch (SecurityException e) {
      noMediaAccess = true;
      bindMediaController(null);
    }
    ui.removeCallbacks(mediaProgressTick);
    if (isAnyMediaPlaying()) ui.post(mediaProgressTick);
  }

  private void stopMedia() {
    try { msm.removeOnActiveSessionsChangedListener(sessionsListener); } catch (Exception ignored) {}
    if (mediaCtl != null) mediaCtl.unregisterCallback(mediaCb);
    mediaCtl = null;
    ui.removeCallbacks(mediaProgressTick);
  }

  private void pickSession(List<MediaController> list) {
    MediaController best = null;
    if (list != null) {
      for (MediaController c : list) {
        PlaybackState s = c.getPlaybackState();
        if (s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING)) {
          best = c;
          break;
        }
      }
      if (best == null && mediaCtl != null) {
        String curPkg = mediaCtl.getPackageName();
        for (MediaController c : list) {
          if (curPkg != null && curPkg.equals(c.getPackageName()) && c.getMetadata() != null) {
            best = c;
            break;
          }
        }
      }
      if (best == null) {
        for (MediaController c : list) {
          MediaMetadata md = c.getMetadata();
          if (md != null && (!TextUtils.isEmpty(md.getText(MediaMetadata.METADATA_KEY_TITLE))
              || !TextUtils.isEmpty(md.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)))) {
            best = c;
            break;
          }
        }
      }
      if (best == null && !list.isEmpty()) best = list.get(0);
    }
    if (best != null) {
      PlaybackState bs = best.getPlaybackState();
      if (bs != null && bs.getState() == PlaybackState.STATE_PLAYING) stopLocalPlayer();
    }
    bindMediaController(best);
  }

  private void bindMediaController(MediaController c) {
    if (mediaCtl != null) mediaCtl.unregisterCallback(mediaCb);
    mediaCtl = c;
    if (mediaCtl != null) mediaCtl.registerCallback(mediaCb, ui);
    showMedia();
  }

  private Bitmap cheapBlur(Bitmap src) {
    try {
      Bitmap scaled = Bitmap.createScaledBitmap(src, 24, 24, true);
      if (scaled == src) {
        return src.copy(Bitmap.Config.ARGB_8888, false);
      }
      return scaled;
    } catch (Exception e) { return null; }
  }

  private void updateMediaWaveColors() {
    int tint = mediaArtSeed == 0 ? pal.accent : pal.tintedAccent(mediaArtSeed);
    mediaWave.setColors(tint, ThemePalette.withAlpha(pal.textMuted, mediaArtSeed == 0 ? 90 : 95));
  }

  private void applyMediaArtwork(Bitmap art, Drawable fallback, String nextKey) {
    if (nextKey.equals(shownMediaKey)) return;
    shownMediaKey = nextKey;
    if (art != null && !art.isRecycled()) {
      mediaArt.setPadding(0, 0, 0, 0);
      mediaArt.setImageBitmap(art);
      Bitmap nextBlur = cheapBlur(art);
      Bitmap oldBlur = mediaBlurBmp;
      mediaBlurBmp = nextBlur;
      mediaBgBlur.setImageBitmap(nextBlur);
      if (oldBlur != null && oldBlur != nextBlur && oldBlur != art && !oldBlur.isRecycled()) {
        oldBlur.recycle();
      }
      mediaArtSeed = ThemePalette.extractSeed(art, 0);
    } else {
      int pad = dp(fallback instanceof Icons.Glyph ? 22 : 18);
      mediaArt.setPadding(pad, pad, pad, pad);
      mediaArt.setImageDrawable(fallback != null ? fallback : Icons.of(Icons.NOTE, pal.textMuted));
      mediaBgBlur.setImageDrawable(null);
      if (mediaBlurBmp != null && !mediaBlurBmp.isRecycled()) mediaBlurBmp.recycle();
      mediaBlurBmp = null;
      mediaArtSeed = 0;
    }
    updateMediaWaveColors();
  }

  private void showMedia() {
    if (mediaTitle == null) return;
    MediaMetadata m = mediaCtl == null ? null : mediaCtl.getMetadata();
    PlaybackState s = mediaCtl == null ? null : mediaCtl.getPlaybackState();

    if (mediaCtl == null || m == null) {
      if (noMediaAccess) {
        btnPlay.setImageDrawable(Icons.of(Icons.PLAY, pal.textPrimary));
        mediaBadge.setText(R.string.media_music);
        mediaTitle.setText(R.string.media_need_access);
        mediaArtist.setText(R.string.media_tap_allow);
        applyMediaArtwork(null, Icons.of(Icons.NOTE, pal.textMuted), "no_access");
        mediaWave.setState(0f, false);
        mediaPos.setText("0:00");
        mediaDur.setText("0:00");
        return;
      }
      if (isBluetoothConnected()) {
        btnPlay.setImageDrawable(Icons.of(Icons.PLAY, pal.textPrimary));
        mediaBadge.setText(R.string.bt_label);
        mediaTitle.setText(R.string.media_bluetooth);
        mediaArtist.setText(R.string.media_bluetooth_hint);
        applyMediaArtwork(null, Icons.of(Icons.BT, pal.textSecondary), "bt_idle");
        mediaWave.setState(0f, false);
        mediaPos.setText("0:00");
        mediaDur.setText("0:00");
        return;
      }
      LocalTrack lt = currentLocalTrack();
      if (lt != null) {
        btnPlay.setImageDrawable(Icons.of(localPlaying ? Icons.PAUSE : Icons.PLAY, pal.textPrimary));
        mediaBadge.setText(R.string.media_local_badge);
        mediaTitle.setText(lt.title);
        mediaArtist.setText(lt.artist.isEmpty() ? getString(R.string.media_unknown_artist) : lt.artist);
        if (lt.art == null) loadLocalTrackArtAsync(lt);
        String lKey = "local|" + lt.uri + "|" + (lt.art == null ? 0 : System.identityHashCode(lt.art));
        applyMediaArtwork(lt.art, Icons.of(Icons.NOTE, pal.textMuted), lKey);
        updateMediaProgress();
        ui.removeCallbacks(mediaProgressTick);
        if (localPlaying) ui.postDelayed(mediaProgressTick, 1000);
        return;
      }

      btnPlay.setImageDrawable(Icons.of(Icons.PLAY, pal.textPrimary));
      mediaBadge.setText(R.string.media_music);
      mediaTitle.setText(R.string.media_nothing);
      mediaArtist.setText(R.string.media_tap_open);
      applyMediaArtwork(null, Icons.of(Icons.NOTE, pal.textMuted), "empty");
      mediaWave.setState(0f, false);
      mediaPos.setText("0:00");
      mediaDur.setText("0:00");
      return;
    }

    boolean playing = s != null && s.getState() == PlaybackState.STATE_PLAYING;
    btnPlay.setImageDrawable(Icons.of(playing ? Icons.PAUSE : Icons.PLAY, pal.textPrimary));

    String app = appLabel(mediaCtl.getPackageName());
    mediaBadge.setText(app.toUpperCase(Locale.getDefault()));

    CharSequence title = m.getText(MediaMetadata.METADATA_KEY_TITLE);
    if (TextUtils.isEmpty(title)) title = m.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
    CharSequence artist = m.getText(MediaMetadata.METADATA_KEY_ARTIST);
    if (TextUtils.isEmpty(artist)) artist = m.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
    mediaTitle.setText(TextUtils.isEmpty(title) ? app : title);
    mediaArtist.setText(TextUtils.isEmpty(artist) ? "" : artist);

    Bitmap art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
    if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
    if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);

    String key = mediaCtl.getPackageName() + "|" + title + "|" + artist + "|"
        + (art == null ? 0 : (art.getWidth() + "x" + art.getHeight() + "@" + System.identityHashCode(art)));
    Drawable appIc = art == null ? loadAppIcon(mediaCtl.getPackageName(), null) : null;
    applyMediaArtwork(art, appIc != null ? appIc : Icons.of(Icons.NOTE, pal.textMuted), key);
    updateMediaProgress();
    ui.removeCallbacks(mediaProgressTick);
    if (playing) ui.postDelayed(mediaProgressTick, 1000);
  }

  private void updateMediaProgress() {
    if (mediaWave == null) return;
    if (mediaCtl == null) {
      LocalTrack lt = currentLocalTrack();
      if (lt != null && lt.durationMs > 0L) {
        long pos = (localPlayer != null && (localPlaying || localPlayer.getCurrentPosition() > 0))
            ? localPlayer.getCurrentPosition() : 0L;
        pos = Math.max(0L, Math.min(lt.durationMs, pos));
        mediaWave.setState((float) pos / (float) lt.durationMs, localPlaying);
        mediaPos.setText(formatClockMs(pos));
        mediaDur.setText(formatClockMs(lt.durationMs));
      } else {
        mediaWave.setState(0f, false);
        mediaPos.setText("0:00");
        mediaDur.setText("0:00");
      }
      return;
    }
    MediaMetadata m = mediaCtl.getMetadata();
    PlaybackState s = mediaCtl.getPlaybackState();
    long dur = m == null ? 0L : m.getLong(MediaMetadata.METADATA_KEY_DURATION);
    boolean playing = s != null && s.getState() == PlaybackState.STATE_PLAYING;
    if (s == null || dur <= 0L) {
      mediaWave.setState(0f, playing);
      mediaPos.setText("0:00");
      mediaDur.setText("0:00");
      return;
    }
    long pos = s.getPosition();
    if (playing && s.getLastPositionUpdateTime() > 0) {
      pos += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
    }
    pos = Math.max(0L, Math.min(dur, pos));
    mediaWave.setState((float) pos / (float) dur, playing);
    mediaPos.setText(formatClockMs(pos));
    mediaDur.setText(formatClockMs(dur));
  }

  private String formatClockMs(long ms) {
    long sec = ms / 1000L;
    return (sec / 60L) + ":" + String.format(Locale.US, "%02d", sec % 60L);
  }

  private void sendMediaAction(int keyCode) {
    if (mediaCtl != null) {
      MediaController.TransportControls tc = mediaCtl.getTransportControls();
      if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) tc.skipToPrevious();
      else if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) tc.skipToNext();
      else {
        PlaybackState s = mediaCtl.getPlaybackState();
        if (s != null && s.getState() == PlaybackState.STATE_PLAYING) tc.pause();
        else tc.play();
      }
      return;
    }
    if (!isBluetoothConnected() && currentLocalTrack() != null) {
      if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) stepLocalTrack(-1);
      else if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) stepLocalTrack(1);
      else toggleLocalPlayback();
      return;
    }
    systemMediaKey(keyCode);
  }

  private void systemMediaKey(int code) {
    AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
    if (am == null) return;
    try {
      am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
      am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    } catch (Exception ignored) {}
  }

  private void openActiveMediaApp() {
    if (noMediaAccess) {
      startSafe(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
      return;
    }
    if (mediaCtl != null && openApp(mediaCtl.getPackageName(), null)) return;
    if (isBluetoothConnected()) {
      openBluetoothApp();
      return;
    }
    for (String pkg : new String[]{"com.dd3boh.outertune", "org.smarttube.stable", "dev.anilbeesetti.nextplayer", "com.spotify.music", "com.autochips.bluetooth", "com.acloud.stub.localmusic"}) {
      if (openApp(pkg, null)) return;
    }
    openDrawer(-1);
  }

  private boolean hasAudioPermission() {
    if (Build.VERSION.SDK_INT >= 33) {
      return checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }
    return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
  }

  private void requestAudioPermission() {
    String perm = Build.VERSION.SDK_INT >= 33
        ? Manifest.permission.READ_MEDIA_AUDIO
        : Manifest.permission.READ_EXTERNAL_STORAGE;
    requestPermissions(new String[]{perm}, REQ_AUDIO);
  }

  private LocalTrack currentLocalTrack() {
    List<LocalTrack> list = localTracks;
    if (list == null || list.isEmpty()) return null;
    if (localIdx < 0 || localIdx >= list.size()) localIdx = 0;
    return list.get(localIdx);
  }

  private void scanLocalTracksAsync() {
    if (localScanning || !hasAudioPermission()) return;
    localScanning = true;
    bgExec.execute(() -> {
      List<LocalTrack> found = new ArrayList<>();
      String[] proj = {
          MediaStore.Audio.Media._ID,
          MediaStore.Audio.Media.TITLE,
          MediaStore.Audio.Media.ARTIST,
          MediaStore.Audio.Media.DURATION,
          MediaStore.Audio.Media.ALBUM_ID
      };
      try (Cursor c = getContentResolver().query(
          MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
          proj,
          MediaStore.Audio.Media.IS_MUSIC + "!=0",
          null,
          MediaStore.Audio.Media.TITLE + " ASC")) {
        if (c != null) {
          int colId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
          int colTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
          int colArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
          int colDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
          int colAlb = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID);
          while (c.moveToNext() && found.size() < 50) {
            long id = c.getLong(colId);
            long dur = c.getLong(colDur);
            if (dur < 5_000L) continue;
            String title = c.getString(colTitle);
            String artist = c.getString(colArtist);
            long albId = c.getLong(colAlb);
            Uri uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
            found.add(new LocalTrack(uri, title == null ? "" : title,
                (artist == null || "<unknown>".equalsIgnoreCase(artist)) ? "" : artist, dur, albId));
          }
        }
      } catch (Exception ignored) {}
      localTracks = found;
      localScanning = false;
      ui.post(() -> {
        if (!isDestroyed() && !isFinishing()) showMedia();
      });
    });
  }

  private void loadLocalTrackArtAsync(final LocalTrack track) {
    if (track == null || track.art != null) return;
    bgExec.execute(() -> {
      Bitmap bmp = null;
      MediaMetadataRetriever mmr = new MediaMetadataRetriever();
      try {
        mmr.setDataSource(this, track.uri);
        byte[] pic = mmr.getEmbeddedPicture();
        if (pic != null && pic.length > 0) {
          bmp = decodeBoundedBitmap(pic, 256);
        }
      } catch (Exception ignored) {
      } finally {
        try { mmr.release(); } catch (Exception ignored) {}
      }
      if (bmp == null && track.albumId > 0L) {
        Uri albumArtUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), track.albumId);
        try (InputStream in = getContentResolver().openInputStream(albumArtUri)) {
          if (in != null) bmp = BitmapFactory.decodeStream(in);
        } catch (Exception ignored) {}
      }
      if (bmp != null) {
        track.art = bmp;
        ui.post(() -> {
          if (!isDestroyed() && !isFinishing()) showMedia();
        });
      }
    });
  }

  private static Bitmap decodeBoundedBitmap(byte[] data, int maxPx) {
    BitmapFactory.Options opts = new BitmapFactory.Options();
    opts.inJustDecodeBounds = true;
    BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    int sample = 1;
    while (opts.outWidth / (sample * 2) >= maxPx && opts.outHeight / (sample * 2) >= maxPx) {
      sample *= 2;
    }
    opts.inJustDecodeBounds = false;
    opts.inSampleSize = sample;
    return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
  }

  private void startLocalTrackFromZero(LocalTrack lt) {
    stopLocalPlayer();
    if (lt == null) return;
    try {
      localPlayer = new MediaPlayer();
      localPlayer.setDataSource(this, lt.uri);
      localPlayer.setOnPreparedListener(mp -> {
        mp.seekTo(0);
        mp.start();
        localPlaying = true;
        showMedia();
      });
      localPlayer.setOnCompletionListener(mp -> stepLocalTrack(1));
      localPlayer.setOnErrorListener((mp, what, extra) -> {
        stopLocalPlayer();
        showMedia();
        return true;
      });
      localPlayer.prepareAsync();
    } catch (Exception e) {
      stopLocalPlayer();
      showMedia();
    }
  }

  private void toggleLocalPlayback() {
    LocalTrack lt = currentLocalTrack();
    if (lt == null) return;
    if (localPlayer == null) {
      startLocalTrackFromZero(lt);
      return;
    }
    try {
      if (localPlaying) {
        localPlayer.pause();
        localPlaying = false;
      } else {
        localPlayer.start();
        localPlaying = true;
      }
      showMedia();
    } catch (Exception e) {
      startLocalTrackFromZero(lt);
    }
  }

  private void stepLocalTrack(int delta) {
    List<LocalTrack> list = localTracks;
    if (list == null || list.isEmpty()) return;
    boolean shouldPlay = localPlaying;
    stopLocalPlayer();
    localIdx = (localIdx + delta + list.size()) % list.size();
    if (shouldPlay) startLocalTrackFromZero(list.get(localIdx));
    else showMedia();
  }

  private void stopLocalPlayer() {
    localPlaying = false;
    if (localPlayer != null) {
      try { localPlayer.stop(); } catch (Exception ignored) {}
      try { localPlayer.release(); } catch (Exception ignored) {}
      localPlayer = null;
    }
  }

  // ---------- App Drawer (Horizontal Paginated 4x3 Pages + Lazy Per-Page Icons + Bottom Dots + X Button) ----------

  private String displayAppLabel(String pkg, String rawLabel) {
    if (pkg != null) {
      String custom = sp.getString("app_alias_" + pkg, null);
      if (custom != null && !custom.trim().isEmpty()) return custom.trim();
      if ("es".equals(Locale.getDefault().getLanguage())) {
        if ("me.zhanghai.android.files".equals(pkg)) return "Archivos";
        if ("org.fossify.gallery".equals(pkg)) return "Fotos";
        if ("org.smarttube.stable".equals(pkg) || "com.liskovsoft.smarttubetv.beta".equals(pkg)) return "YouTube";
        if ("dev.anilbeesetti.nextplayer".equals(pkg)) return "Videos";
        if ("com.dd3boh.outertune".equals(pkg)) return "Música";
        if ("app.organicmaps".equals(pkg) || "app.organicmaps.web".equals(pkg)) return "Mapas";
      }
    }
    return rawLabel;
  }

  private List<AppItem> loadAppMetadataSync() {
    PackageManager pm = getPackageManager();
    List<ResolveInfo> raw = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
    String self = getPackageName();
    List<AppItem> list = new ArrayList<>(raw.size());
    for (ResolveInfo r : raw) {
      if (r.activityInfo == null || self.equals(r.activityInfo.packageName)) continue;
      String pkg = r.activityInfo.packageName;
      list.add(new AppItem(r, displayAppLabel(pkg, String.valueOf(r.loadLabel(pm))), pkg, r.activityInfo.name));
    }
    Collections.sort(list, (a, b) -> a.label.compareToIgnoreCase(b.label));
    return list;
  }

  private void preloadAppsAsync() {
    if (appsPreloading) return;
    appsPreloading = true;
    bgExec.execute(() -> {
      try {
        cachedApps = loadAppMetadataSync();
      } catch (Exception ignored) {
      } finally {
        appsPreloading = false;
      }
    });
  }

  private void openDrawer(final int assignSlot) {
    if (drawerOverlay != null) return;
    final boolean hadOverlay = hasAnyOverlay();
    final PackageManager pm = getPackageManager();
    List<AppItem> list = cachedApps;
    if (list == null) {
      list = loadAppMetadataSync();
      cachedApps = list;
    }
    final List<AppItem> apps = list;

    drawerOverlay = new FrameLayout(this);
    drawerOverlay.setBackground(pal.rootBackground());
    drawerOverlay.setClickable(true);

    final int pageCount = Math.max(1, (apps.size() + 11) / 12);
    final int[] curPage = {0};
    final View[] pageViews = new View[pageCount];
    final View[] dotViews = new View[pageCount];
    final ImageView[] iconViews = new ImageView[apps.size()];
    final boolean[] pageLoaded = new boolean[pageCount];
    final android.view.animation.DecelerateInterpolator decel = new android.view.animation.DecelerateInterpolator();

    final Runnable[] refreshDots = new Runnable[1];
    final java.util.function.BiConsumer<Integer, Boolean>[] goToPage = new java.util.function.BiConsumer[1];
    final java.util.function.IntConsumer loadPageIconsAsync = p -> {
      if (p < 0 || p >= pageCount || pageLoaded[p]) return;
      pageLoaded[p] = true;
      final int start = p * 12;
      final int end = Math.min(apps.size(), start + 12);
      boolean allCached = true;
      for (int i = start; i < end; i++) {
        AppItem it = apps.get(i);
        if (it.icon != null) {
          if (iconViews[i] != null && iconViews[i].getDrawable() == null) iconViews[i].setImageDrawable(it.icon);
        } else {
          allCached = false;
        }
      }
      if (allCached) return;
      bgExec.execute(() -> {
        for (int i = start; i < end; i++) {
          if (drawerOverlay == null) return;
          final AppItem it = apps.get(i);
          if (it.icon == null) {
            try { it.icon = it.info.loadIcon(pm); } catch (Exception ignored) {}
          }
          final Drawable d = it.icon;
          final ImageView target = iconViews[i];
          if (d != null && target != null) {
            ui.post(() -> {
              if (isDestroyed() || isFinishing() || drawerOverlay == null || target.getDrawable() != null) return;
              target.setAlpha(0f);
              target.setImageDrawable(d);
              target.animate().alpha(1f).setDuration(90).start();
            });
          }
        }
      });
    };

    // Top-level vertical layout inside drawer (tighter top padding, keeps left rail visible!)
    LinearLayout shell = new LinearLayout(this);
    shell.setOrientation(LinearLayout.VERTICAL);
    shell.setPadding(dp(16), dp(6), dp(22), dp(8));
    drawerOverlay.addView(shell, new FrameLayout.LayoutParams(-1, -1));

    // Top bar: ONLY subtle prompt when assigning a slot, plus Reset (if assigned) and crisp X icon button
    LinearLayout topRow = new LinearLayout(this);
    topRow.setOrientation(LinearLayout.HORIZONTAL);
    topRow.setGravity(Gravity.CENTER_VERTICAL);
    if (assignSlot >= 0) {
      final boolean isCustomRail = assignSlot >= ASSIGN_CUSTOM_SLOT_BASE;
      final int customIdx = assignSlot - ASSIGN_CUSTOM_SLOT_BASE;
      TextView prompt = mkText(13, pal.textSecondary, ThemePalette.fontMono);
      prompt.setText(getString(R.string.choose_shortcut_app).toUpperCase(Locale.getDefault()));
      topRow.addView(prompt, new LinearLayout.LayoutParams(0, -2, 1));
      boolean canReset = isCustomRail
          ? (SLOT_APP.equals(railCustomModes[customIdx]) || sp.contains("rail_slot_app_" + customIdx))
          : sp.contains("dock_slot_" + assignSlot);
      if (canReset) {
        TextView reset = mkActionBtn(getString(R.string.remove_shortcut), false);
        reset.setOnClickListener(v -> {
          closeDrawer();
          if (isCustomRail) saveRailSlotApp(customIdx, null);
          else saveDockAssignment(assignSlot, null);
          refreshSettingsInPlace();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.rightMargin = dp(10);
        topRow.addView(reset, rlp);
      }
    } else {
      topRow.addView(new View(this), new LinearLayout.LayoutParams(0, dp(1), 1));
    }

    ImageView closeX = new ImageView(this);
    closeX.setScaleType(ImageView.ScaleType.FIT_CENTER);
    closeX.setPadding(dp(9), dp(9), dp(9), dp(9));
    closeX.setBackground(pal.pressable(0x18FFFFFF, 0x33FFFFFF, dp(20), dp(1)));
    closeX.setImageDrawable(Icons.of(Icons.CLOSE, pal.textPrimary));
    closeX.setOnClickListener(v -> closeDrawer());
    topRow.addView(closeX, new LinearLayout.LayoutParams(dp(40), dp(40)));
    shell.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

    // Horizontal swipe pager container for 4x3 pages
    final FrameLayout pagerBox = new FrameLayout(this) {
      float dx0, dy0;
      boolean dragging = false;
      final float slop = dp(16);

      @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
          case MotionEvent.ACTION_DOWN:
            dx0 = ev.getX();
            dy0 = ev.getY();
            dragging = false;
            break;
          case MotionEvent.ACTION_MOVE:
            float adx = Math.abs(ev.getX() - dx0);
            float ady = Math.abs(ev.getY() - dy0);
            if (adx > slop && adx > ady * 1.2f) {
              dragging = true;
              return true;
            }
            break;
        }
        return false;
      }

      @Override public boolean onTouchEvent(MotionEvent ev) {
        int w = getWidth();
        if (w <= 0) return false;
        switch (ev.getActionMasked()) {
          case MotionEvent.ACTION_DOWN:
            dx0 = ev.getX();
            dy0 = ev.getY();
            return true;
          case MotionEvent.ACTION_MOVE: {
            float delta = ev.getX() - dx0;
            // Gentle resistance at edges
            if ((curPage[0] == 0 && delta > 0) || (curPage[0] == pageCount - 1 && delta < 0)) {
              delta *= 0.35f;
            }
            for (int p = 0; p < pageCount; p++) {
              pageViews[p].animate().cancel();
              pageViews[p].setTranslationX((p - curPage[0]) * (float) w + delta);
            }
            return true;
          }
          case MotionEvent.ACTION_UP:
          case MotionEvent.ACTION_CANCEL: {
            float delta = ev.getX() - dx0;
            int threshold = dp(65);
            if (delta < -threshold && curPage[0] < pageCount - 1) {
              goToPage[0].accept(curPage[0] + 1, true);
            } else if (delta > threshold && curPage[0] > 0) {
              goToPage[0].accept(curPage[0] - 1, true);
            } else if (delta > threshold * 1.4f && curPage[0] == 0) {
              closeDrawer();
            } else {
              goToPage[0].accept(curPage[0], true);
            }
            dragging = false;
            return true;
          }
        }
        return super.onTouchEvent(ev);
      }
    };

    boolean compact = isCompactHeight();
    int iconSz = dp(compact ? 50 : 58);

    // Build exact 4x3 pages (12 apps per page)
    for (int p = 0; p < pageCount; p++) {
      LinearLayout page = new LinearLayout(this);
      page.setOrientation(LinearLayout.VERTICAL);
      page.setPadding(dp(8), dp(4), dp(8), dp(4));

      int startIdx = p * 12;
      for (int r = 0; r < 3; r++) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int c = 0; c < 4; c++) {
          int itemPos = startIdx + r * 4 + c;
          if (itemPos < apps.size()) {
            final AppItem item = apps.get(itemPos);

            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setPadding(dp(6), dp(6), dp(6), dp(6));
            tile.setBackground(pal.pressable(Color.TRANSPARENT, Color.TRANSPARENT, dp(16), 0));

            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            if (item.icon != null) iv.setImageDrawable(item.icon);
            iconViews[itemPos] = iv;
            tile.addView(iv, new LinearLayout.LayoutParams(iconSz, iconSz));

            TextView lbl = mkText(compact ? 12 : 13, pal.textPrimary, ThemePalette.fontMedium);
            lbl.setGravity(Gravity.CENTER);
            lbl.setMaxLines(2);
            lbl.setEllipsize(TextUtils.TruncateAt.END);
            lbl.setPadding(0, dp(6), 0, 0);
            lbl.setText(item.label);
            tile.addView(lbl, new LinearLayout.LayoutParams(-1, -2));

            tile.setOnClickListener(v -> {
              closeDrawer();
              if (assignSlot >= 0) {
                String[] chosen = new String[]{item.label, item.pkg, item.cls};
                if (assignSlot >= ASSIGN_CUSTOM_SLOT_BASE) {
                  saveRailSlotApp(assignSlot - ASSIGN_CUSTOM_SLOT_BASE, chosen);
                } else {
                  saveDockAssignment(assignSlot, chosen);
                }
                refreshSettingsInPlace();
                return;
              }
              startSafe(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                  .setClassName(item.pkg, item.cls));
            });
            if (assignSlot < 0) {
              tile.setOnLongClickListener(v -> {
                showRenameAppDialog(item, lbl);
                return true;
              });
            }
            row.addView(tile, new LinearLayout.LayoutParams(0, -1, 1));
          } else {
            row.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1));
          }
        }
        page.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
      }
      pageViews[p] = page;
      pagerBox.addView(page, new FrameLayout.LayoutParams(-1, -1));
    }

    shell.addView(pagerBox, new LinearLayout.LayoutParams(-1, 0, 1));

    // Bottom Page Indicators — pure monochrome dots, NO island/border!
    LinearLayout dotsDock = new LinearLayout(this);
    dotsDock.setOrientation(LinearLayout.HORIZONTAL);
    dotsDock.setGravity(Gravity.CENTER);
    dotsDock.setPadding(dp(8), dp(4), dp(8), dp(4));

    for (int p = 0; p < pageCount; p++) {
      final int targetP = p;
      View dot = new View(this);
      LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(9), dp(9));
      dlp.leftMargin = dp(6);
      dlp.rightMargin = dp(6);
      dot.setLayoutParams(dlp);
      dot.setOnClickListener(v -> goToPage[0].accept(targetP, true));
      dotViews[p] = dot;
      dotsDock.addView(dot);
    }

    LinearLayout.LayoutParams dWrapLp = new LinearLayout.LayoutParams(-2, -2);
    dWrapLp.gravity = Gravity.CENTER_HORIZONTAL;
    dWrapLp.topMargin = dp(2);
    shell.addView(dotsDock, dWrapLp);

    refreshDots[0] = () -> {
      for (int p = 0; p < pageCount; p++) {
        boolean act = (p == curPage[0]);
        LinearLayout.LayoutParams dlp = (LinearLayout.LayoutParams) dotViews[p].getLayoutParams();
        dlp.width = dp(act ? 24 : 9);
        dlp.height = dp(9);
        dotViews[p].setLayoutParams(dlp);
        GradientDrawable dg = new GradientDrawable();
        dg.setCornerRadius(dp(5));
        dg.setColor(act ? 0xFFFFFFFF : 0x4DFFFFFF);
        dotViews[p].setBackground(dg);
      }
    };

    goToPage[0] = (target, anim) -> {
      curPage[0] = Math.max(0, Math.min(pageCount - 1, target));
      int w = pagerBox.getWidth();
      if (w > 0) {
        for (int p = 0; p < pageCount; p++) {
          float tx = (p - curPage[0]) * (float) w;
          if (anim) {
            pageViews[p].animate().translationX(tx).setDuration(190).setInterpolator(decel).start();
          } else {
            pageViews[p].setTranslationX(tx);
          }
        }
      }
      refreshDots[0].run();
      loadPageIconsAsync.accept(curPage[0]);
    };

    pagerBox.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
      if (r - l != orr - ol) goToPage[0].accept(curPage[0], false);
    });
    refreshDots[0].run();
    loadPageIconsAsync.accept(0);

    attachOverlay(drawerOverlay, hadOverlay);
    updateStageActive();
    updateRailSelection();
  }

  private void closeDrawer() {
    if (drawerOverlay == null) return;
    contentArea.removeView(drawerOverlay);
    drawerOverlay = null;
    updateStageActive();
    updateRailSelection();
  }

  // ---------- Settings Overlay (Uses Main Persistent Left Rail — NO Duplicate Sidebar!) ----------

  private void openSettings() {
    if (settingsOverlay != null) return;
    final boolean hadOverlay = hasAnyOverlay();
    settingsOverlay = new FrameLayout(this);
    settingsOverlay.setBackground(pal.rootBackground());
    settingsOverlay.setClickable(true);

    LinearLayout right = new LinearLayout(this);
    right.setOrientation(LinearLayout.VERTICAL);
    settingsOverlay.addView(right, new FrameLayout.LayoutParams(-1, -1));

    LinearLayout top = new LinearLayout(this);
    top.setOrientation(LinearLayout.HORIZONTAL);
    top.setGravity(Gravity.CENTER_VERTICAL);
    top.setPadding(dp(24), dp(12), dp(24), dp(10));

    TextView hdr = mkText(16, pal.textPrimary, ThemePalette.fontMono);
    hdr.setLetterSpacing(0.22f);
    hdr.setText(R.string.settings_title);
    top.addView(hdr, new LinearLayout.LayoutParams(0, -2, 1));

    ImageView closeBtn = new ImageView(this);
    closeBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
    closeBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
    closeBtn.setBackground(pal.pressable(0x18FFFFFF, 0x33FFFFFF, dp(18), dp(1)));
    closeBtn.setImageDrawable(Icons.of(Icons.CLOSE, pal.textPrimary));
    closeBtn.setOnClickListener(v -> closeSettings());
    top.addView(closeBtn, new LinearLayout.LayoutParams(dp(36), dp(36)));
    right.addView(top);
    right.addView(mkHairline());

    settingsScroll = new ScrollView(this);
    settingsList = new LinearLayout(this);
    settingsList.setOrientation(LinearLayout.VERTICAL);
    settingsList.setPadding(dp(28), dp(6), dp(28), dp(28));
    settingsScroll.addView(settingsList, new FrameLayout.LayoutParams(-1, -2));
    right.addView(settingsScroll, new LinearLayout.LayoutParams(-1, 0, 1));

    refreshSettingsInPlace();

    attachOverlay(settingsOverlay, hadOverlay);
    updateStageActive();
    updateRailSelection();
  }

  private void refreshSettingsInPlace() {
    if (settingsOverlay == null || settingsList == null) return;
    final int sy = settingsScroll != null ? settingsScroll.getScrollY() : 0;
    final LinearLayout list = settingsList;
    list.removeAllViews();

    addSectionHeader(list, R.string.sec_system);
    addSettingRow(list, Icons.HOME, getString(R.string.set_default_launcher),
        getString(R.string.set_default_launcher_sub), null,
        v -> startSafe(new Intent(Settings.ACTION_HOME_SETTINGS)));
    addSettingRow(list, Icons.SETTINGS, getString(R.string.set_android_settings),
        getString(R.string.set_android_settings_sub), null,
        v -> startSafe(new Intent(Settings.ACTION_SETTINGS)));
    String curLang = sp.getString("lang", "auto");
    int langIdx = "es".equals(curLang) ? 1 : ("en".equals(curLang) ? 2 : 0);
    addSegmentedRow(list, Icons.SETTINGS, getString(R.string.set_lang_label),
        new String[]{getString(R.string.lang_auto), getString(R.string.lang_es), getString(R.string.lang_en)},
        langIdx, idx -> {
          String code = idx == 1 ? "es" : (idx == 2 ? "en" : "auto");
          sp.edit().putString("lang", code).apply();
          recreate();
        });

    addSectionHeader(list, R.string.sec_appearance);
    addSegmentedRow(list, pal.night ? Icons.MOON : Icons.SUN, getString(R.string.set_theme_mode),
        new String[]{getString(R.string.theme_auto), getString(R.string.theme_dark), getString(R.string.theme_light)},
        themeMode, this::switchThemeMode);

    addSectionHeader(list, R.string.sec_dock);
    addSegmentedRow(list, Icons.APPS, getString(R.string.set_rail_count),
        new String[]{"5", "6", "7"}, Math.max(0, Math.min(2, railCount - 5)), idx -> {
          railCount = 5 + idx;
          sp.edit().putInt("rail_count", railCount).apply();
          rebuildRailSlots();
          refreshSettingsInPlace();
        });
    addSettingRow(list, Icons.NAVI, getString(R.string.rail_nav_title), navSlotSubtitle(), null,
        v -> showNavAppPickerDialog());
    addSettingRow(list, railSlotGlyph(0), getString(R.string.rail_slot_a), railSlotSubtitle(0), null,
        v -> showRailSlotPickerDialog(0));
    if (railCount >= 6) {
      addSettingRow(list, railSlotGlyph(1), getString(R.string.rail_slot_b), railSlotSubtitle(1), null,
          v -> showRailSlotPickerDialog(1));
    }
    if (railCount >= 7) {
      addSettingRow(list, railSlotGlyph(2), getString(R.string.rail_slot_c), railSlotSubtitle(2), null,
          v -> showRailSlotPickerDialog(2));
    }
    addSettingRow(list, Icons.HOME, getString(R.string.dock_reset_all), getString(R.string.dock_reset_sub), null, v -> {
      railCount = 5;
      SharedPreferences.Editor ed = sp.edit();
      ed.putInt("rail_count", 5);
      for (int i = 0; i < 3; i++) {
        railCustomModes[i] = DEFAULT_CUSTOM_SLOTS[i];
        ed.putString("rail_slot_" + i, DEFAULT_CUSTOM_SLOTS[i]);
        ed.remove("rail_slot_app_" + i);
      }
      ed.remove("dock_slot_0");
      ed.apply();
      rebuildRailSlots();
      refreshSettingsInPlace();
    });

    addSectionHeader(list, R.string.sec_indicators);
    addToggleRow(list, Icons.RADIO, getString(R.string.set_show_fm), getString(R.string.set_show_fm_sub),
        showFmCard, on -> {
          showFmCard = on;
          sp.edit().putBoolean("show_fm", on).apply();
          if (fmCard != null) fmCard.setVisibility(on ? View.VISIBLE : View.GONE);
          if (mediaArt != null) {
            int sz = mediaArtSizePx();
            android.view.ViewGroup.LayoutParams lp = mediaArt.getLayoutParams();
            lp.width = sz;
            lp.height = sz;
            mediaArt.setLayoutParams(lp);
          }
        });
    addToggleRow(list, Icons.WIFI, getString(R.string.set_show_conn), getString(R.string.set_show_conn_sub),
        showConnIcons, on -> {
          showConnIcons = on;
          sp.edit().putBoolean("show_conn", on).apply();
          updateConnectionIcons();
        });
    addToggleRow(list, Icons.WEATHER, getString(R.string.set_show_weather), getString(R.string.set_show_weather_sub),
        showWeather, on -> {
          showWeather = on;
          sp.edit().putBoolean("show_weather", on).apply();
          if (on) maybeFetchWeather();
          updateConnectionIcons();
        });
    addSegmentedRow(list, Icons.GPS, getString(R.string.set_units),
        new String[]{getString(R.string.units_metric), getString(R.string.units_imperial)},
        mph ? 1 : 0, idx -> {
          mph = (idx == 1);
          sp.edit().putBoolean("mph", mph).apply();
          if (carStage != null) carStage.setGaugeConfig(speedLimit, mph);
          updateSpeedDisplay();
          updateTelemetryViews();
        });

    addSectionHeader(list, R.string.sec_vehicle);
    addSettingRow(list, Icons.CAR, getString(R.string.set_vehicle_info),
        sp.getString("car_name", getString(R.string.car_default_name)), null, v -> showEditCarDialog());
    addSettingRow(list, Icons.GPS, getString(R.string.set_vehicle_odo),
        formatOdometer(vehicleOdoM), null, v -> showEditOdometerDialog());
    addSettingRow(list, Icons.GPS, getString(R.string.set_vehicle_max_speed),
        formatSpeedDecimal(vehicleMaxKmh), null, v -> showMaxSpeedDialog());
    boolean hasCustomPhoto = new File(getFilesDir(), CAR_PHOTO_FILE).isFile();
    addSettingRow(list, Icons.CAR, getString(R.string.set_vehicle_photo),
        getString(hasCustomPhoto ? R.string.set_vehicle_photo_custom : R.string.set_vehicle_photo_sub), null,
        v -> showPhotoPickerDialog(hasCustomPhoto));

    int limitIdx = 1;
    for (int i = 0; i < SPEED_LIMITS.length; i++) if (SPEED_LIMITS[i] == speedLimit) limitIdx = i;
    addSegmentedRow(list, Icons.GPS, getString(R.string.set_speed_limit),
        new String[]{"120", "150", "200", "300"}, limitIdx, idx -> {
          speedLimit = SPEED_LIMITS[idx];
          sp.edit().putInt("speed_limit", speedLimit).apply();
          if (carStage != null) carStage.setGaugeConfig(speedLimit, mph);
        });

    addSectionHeader(list, R.string.sec_permissions);
    addSettingRow(list, Icons.NOTE, getString(R.string.set_notif_access),
        getString(noMediaAccess ? R.string.set_notif_needed : R.string.set_notif_granted), null,
        v -> startSafe(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
    boolean hasLoc = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    addSettingRow(list, Icons.GPS, getString(R.string.set_loc_perm),
        getString(hasLoc ? R.string.set_loc_granted : R.string.set_loc_needed), null,
        v -> {
          if (!hasLoc) requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_LOCATION);
          else startSafe(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        });
    boolean hasOverlay = Settings.canDrawOverlays(this);
    addSettingRow(list, Icons.APPS, getString(R.string.set_overlay_perm),
        getString(hasOverlay ? R.string.set_overlay_granted : R.string.set_overlay_needed), null,
        v -> startSafe(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:" + getPackageName()))));
    boolean hasAudio = hasAudioPermission();
    addSettingRow(list, Icons.NOTE, getString(R.string.set_audio_perm),
        getString(hasAudio ? R.string.set_audio_granted : R.string.set_audio_needed), null,
        v -> { if (!hasAudio) requestAudioPermission(); });

    addSectionHeader(list, R.string.sec_testing);
    addToggleRow(list, Icons.CAR, getString(R.string.set_demo_speed),
        getString(R.string.set_demo_speed_sub), demoModeEnabled, on -> {
          demoModeEnabled = on;
          sp.edit().putBoolean("demo_mode", on).apply();
          if (!on) demoSpeedIdx = 0;
          updateSpeedDisplay();
          updateGpsIcon();
        });

    if (settingsScroll != null && sy > 0) {
      settingsScroll.post(() -> {
        if (settingsScroll != null) settingsScroll.scrollTo(0, sy);
      });
    }
  }

  private void closeSettings() {
    if (settingsOverlay == null) return;
    contentArea.removeView(settingsOverlay);
    settingsOverlay = null;
    settingsScroll = null;
    settingsList = null;
    updateStageActive();
    updateRailSelection();
  }

  private String navSlotSubtitle() {
    if (sp.contains("dock_slot_0")) {
      String[] a = getDockAssignment(0);
      if (a != null) return a[0];
    }
    String[] auto = findAutoPackage(0);
    return auto != null
        ? getString(R.string.rail_nav_auto, auto[0])
        : getString(R.string.rail_nav_auto_none);
  }

  private String railSlotSubtitle(int customIdx) {
    String mode = railCustomModes[customIdx];
    if (SLOT_FM.equals(mode)) return getString(R.string.rail_opt_fm);
    if (SLOT_TRIPS.equals(mode)) return getString(R.string.rail_opt_trips);
    if (SLOT_APP.equals(mode)) {
      String[] app = getRailSlotApp(customIdx);
      if (app != null) return getString(R.string.rail_opt_other_app_fmt, app[0]);
      return getString(R.string.dock_not_set);
    }
    return getString(R.string.rail_opt_bt);
  }

  private void showNavAppPickerDialog() {
    final PackageManager pm = getPackageManager();
    final Map<String, String> pkgToLabel = new LinkedHashMap<>();
    String myPkg = getPackageName();
    try {
      Intent geo = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"));
      List<ResolveInfo> resolved = pm.queryIntentActivities(geo, 0);
      for (ResolveInfo ri : resolved) {
        if (ri.activityInfo == null) continue;
        String pkg = ri.activityInfo.packageName;
        if (myPkg.equals(pkg) || pm.getLaunchIntentForPackage(pkg) == null) continue;
        if (!pkgToLabel.containsKey(pkg)) pkgToLabel.put(pkg, appLabel(pkg));
      }
    } catch (Exception ignored) {}
    for (String pkg : NAV_PACKAGES) {
      if (pkgToLabel.containsKey(pkg)) continue;
      if (pm.getLaunchIntentForPackage(pkg) != null) {
        pkgToLabel.put(pkg, appLabel(pkg));
      }
    }

    final List<String[]> candidates = new ArrayList<>();
    for (Map.Entry<String, String> e : pkgToLabel.entrySet()) {
      candidates.add(new String[]{e.getValue(), e.getKey()});
    }
    Collections.sort(candidates, (a, b) -> a[0].compareToIgnoreCase(b[0]));

    final String[] labels = new String[1 + candidates.size()];
    labels[0] = getString(R.string.rail_nav_pick_auto);
    for (int i = 0; i < candidates.size(); i++) labels[i + 1] = candidates.get(i)[0];

    AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(R.string.rail_nav_pick_title)
        .setItems(labels, (d, which) -> {
          if (which == 0) {
            saveDockAssignment(0, null);
          } else {
            String[] sel = candidates.get(which - 1);
            saveDockAssignment(0, new String[]{sel[0], sel[1], null});
          }
          refreshSettingsInPlace();
        })
        .setNegativeButton(R.string.cancel, null)
        .create();
    dlg.setOnDismissListener(x -> immersive());
    dlg.show();
  }

  private void showRailSlotPickerDialog(final int customIdx) {
    final String[] items = {
        getString(R.string.rail_opt_bt),
        getString(R.string.rail_opt_fm),
        getString(R.string.rail_opt_trips),
        getString(R.string.rail_opt_other_app)
    };
    AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(R.string.rail_slot_pick_title)
        .setItems(items, (d, which) -> {
          if (which == 3) {
            openDrawer(ASSIGN_CUSTOM_SLOT_BASE + customIdx);
            return;
          }
          String mode = which == 1 ? SLOT_FM : (which == 2 ? SLOT_TRIPS : SLOT_BT);
          railCustomModes[customIdx] = mode;
          sp.edit().putString("rail_slot_" + customIdx, mode).apply();
          rebuildRailSlots();
          refreshSettingsInPlace();
        })
        .setNegativeButton(R.string.cancel, null)
        .create();
    dlg.setOnDismissListener(x -> immersive());
    dlg.show();
  }

  private void addSectionHeader(LinearLayout list, int resId) {
    TextView h = mkText(11, pal.textMuted, ThemePalette.fontMono);
    h.setLetterSpacing(0.20f);
    h.setText(resId);
    h.setPadding(dp(4), dp(22), dp(4), dp(8));
    list.addView(h);
    list.addView(mkHairline());
  }

  private void addSettingRow(LinearLayout list, int glyph, String title, String sub, View trailing, View.OnClickListener click) {
    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(dp(6), dp(14), dp(6), dp(14));
    if (click != null) {
      row.setBackground(pal.pressable(Color.TRANSPARENT, Color.TRANSPARENT, dp(6), 0));
      row.setOnClickListener(click);
    }

    ImageView iv = new ImageView(this);
    iv.setImageDrawable(Icons.of(glyph, pal.textSecondary));
    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(20), dp(20));
    ilp.rightMargin = dp(18);
    row.addView(iv, ilp);

    LinearLayout txt = new LinearLayout(this);
    txt.setOrientation(LinearLayout.VERTICAL);
    TextView t = mkText(15, pal.textPrimary, ThemePalette.fontMono);
    t.setText(title);
    txt.addView(t);
    if (sub != null && !sub.isEmpty()) {
      TextView s = mkText(12, pal.textMuted, ThemePalette.fontMono);
      s.setText(sub);
      s.setPadding(0, dp(3), 0, 0);
      txt.addView(s);
    }
    row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));

    if (trailing != null) row.addView(trailing);
    else if (click != null) {
      TextView chev = mkText(18, pal.textMuted, ThemePalette.fontMono);
      chev.setText("›");
      chev.setPadding(dp(10), 0, dp(4), 0);
      row.addView(chev);
    }
    list.addView(row, new LinearLayout.LayoutParams(-1, -2));
    list.addView(mkHairline());
  }

  interface BoolCb { void onChanged(boolean v); }
  interface IntCb { void onPicked(int idx); }

  private void addToggleRow(LinearLayout list, int glyph, String title, String sub, boolean initial, BoolCb cb) {
    final boolean[] state = {initial};
    FrameLayout track = new FrameLayout(this);
    track.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(26)));
    View thumb = new View(this);
    track.addView(thumb, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER_VERTICAL | Gravity.START));

    Runnable paint = () -> {
      GradientDrawable bg = new GradientDrawable();
      bg.setCornerRadius(dp(13));
      bg.setColor(state[0] ? pal.accent : pal.surfaceElevated);
      bg.setStroke(dp(1), state[0] ? pal.accent : pal.hairline);
      track.setBackground(bg);

      GradientDrawable th = new GradientDrawable();
      th.setShape(GradientDrawable.OVAL);
      th.setColor(state[0] ? pal.onAccent : pal.textMuted);
      thumb.setBackground(th);
      thumb.setTranslationX(state[0] ? dp(24) : dp(3));
    };
    paint.run();

    addSettingRow(list, glyph, title, sub, track, v -> {
      state[0] = !state[0];
      paint.run();
      cb.onChanged(state[0]);
    });
  }

  private void addSegmentedRow(LinearLayout list, int glyph, String title, String[] labels, int selected, IntCb cb) {
    LinearLayout group = new LinearLayout(this);
    group.setOrientation(LinearLayout.HORIZONTAL);
    group.setPadding(dp(3), dp(3), dp(3), dp(3));
    GradientDrawable gb = new GradientDrawable();
    gb.setColor(pal.surfaceElevated);
    gb.setCornerRadius(dp(8));
    gb.setStroke(dp(1), pal.hairline);
    group.setBackground(gb);

    final int[] cur = {selected};
    final TextView[] btns = new TextView[labels.length];
    final Runnable paint = () -> {
      for (int i = 0; i < btns.length; i++) {
        boolean act = (i == cur[0]);
        btns[i].setTextColor(act ? pal.onAccent : pal.textSecondary);
        if (act) {
          GradientDrawable sel = new GradientDrawable();
          sel.setColor(pal.accent);
          sel.setCornerRadius(dp(6));
          btns[i].setBackground(sel);
        } else {
          btns[i].setBackground(null);
        }
      }
    };

    for (int i = 0; i < labels.length; i++) {
      final int idx = i;
      TextView b = mkText(11, pal.textSecondary, ThemePalette.fontMono);
      b.setText(labels[i]);
      b.setPadding(dp(11), dp(7), dp(11), dp(7));
      b.setOnClickListener(v -> {
        if (idx != cur[0]) {
          cur[0] = idx;
          paint.run();
          cb.onPicked(idx);
        }
      });
      btns[i] = b;
      group.addView(b);
    }
    paint.run();
    addSettingRow(list, glyph, title, null, group, null);
  }

  private View mkHairline() {
    View v = new View(this);
    v.setBackgroundColor(pal.hairline);
    v.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(1)));
    return v;
  }

  // ---------- Trip / Viajes Overlay (Recording-Only, 20m Waypoints, Place Names) ----------

  interface StringCb { void onText(String s); }

  private void maybeResolveStartPlace(double lat, double lon) {
    if (resolvingStartPlace || (lat == 0d && lon == 0d)) return;
    resolvingStartPlace = true;
    resolvePlaceAsync(lat, lon, place -> {
      resolvingStartPlace = false;
      if (place != null && !place.isEmpty() && trips.hasActiveTrip()) {
        trips.setStartPlace(place);
        refreshHistoryInPlace();
      }
    });
  }

  private void resolvePlaceAsync(final double lat, final double lon, final StringCb cb) {
    if (lat == 0d && lon == 0d) return;
    bgExec.execute(() -> {
      String resolved = "";
      try {
        if (Geocoder.isPresent()) {
          Geocoder geo = new Geocoder(this, Locale.getDefault());
          @SuppressWarnings("deprecation")
          List<Address> list = geo.getFromLocation(lat, lon, 1);
          if (list != null && !list.isEmpty()) {
            Address a = list.get(0);
            String street = a.getThoroughfare();
            if (street == null || street.trim().isEmpty()) street = a.getSubLocality();
            if (street == null || street.trim().isEmpty()) {
              String feat = a.getFeatureName();
              if (feat != null && !feat.matches("^\\d+[A-Za-z-]?$")) street = feat;
            }
            String city = a.getLocality();
            if (city == null || city.trim().isEmpty()) city = a.getSubAdminArea();
            if (city == null || city.trim().isEmpty()) city = a.getAdminArea();

            String sTrim = street == null ? "" : street.trim();
            String cTrim = city == null ? "" : city.trim();
            if (!sTrim.isEmpty() && !cTrim.isEmpty()) {
              resolved = sTrim.equalsIgnoreCase(cTrim) ? cTrim : (sTrim + ", " + cTrim);
            } else if (!sTrim.isEmpty()) {
              resolved = sTrim;
            } else if (!cTrim.isEmpty()) {
              resolved = cTrim;
            }
          }
        }
      } catch (Exception ignored) {}
      final String out = resolved;
      ui.post(() -> {
        if (isDestroyed() || isFinishing()) return;
        cb.onText(out);
      });
    });
  }

  private void openHistory() {
    if (historyOverlay != null) return;
    final boolean hadOverlay = hasAnyOverlay();
    trips.load();
    historyOverlay = new FrameLayout(this);
    historyOverlay.setBackground(pal.rootBackground());
    historyOverlay.setClickable(true);

    LinearLayout shell = new LinearLayout(this);
    shell.setOrientation(LinearLayout.VERTICAL);
    historyOverlay.addView(shell, new FrameLayout.LayoutParams(-1, -1));

    // Clean Header: Title left + circular X close button right
    LinearLayout top = new LinearLayout(this);
    top.setOrientation(LinearLayout.HORIZONTAL);
    top.setGravity(Gravity.CENTER_VERTICAL);
    top.setPadding(dp(24), dp(12), dp(24), dp(10));

    TextView hdr = mkText(16, pal.textPrimary, ThemePalette.fontMono);
    hdr.setLetterSpacing(0.20f);
    hdr.setText(getString(R.string.trip_history_title).toUpperCase(Locale.getDefault()));
    top.addView(hdr, new LinearLayout.LayoutParams(0, -2, 1));

    ImageView closeBtn = new ImageView(this);
    closeBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
    closeBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
    closeBtn.setBackground(pal.pressable(0x18FFFFFF, 0x33FFFFFF, dp(18), dp(1)));
    closeBtn.setImageDrawable(Icons.of(Icons.CLOSE, pal.textPrimary));
    closeBtn.setOnClickListener(v -> closeHistory());
    top.addView(closeBtn, new LinearLayout.LayoutParams(dp(36), dp(36)));
    shell.addView(top);
    shell.addView(mkHairline());

    ScrollView sv = new ScrollView(this);
    historyBody = new LinearLayout(this);
    historyBody.setOrientation(LinearLayout.VERTICAL);
    historyBody.setPadding(dp(24), dp(14), dp(24), dp(24));
    sv.addView(historyBody, new FrameLayout.LayoutParams(-1, -2));
    shell.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

    refreshHistoryInPlace();

    attachOverlay(historyOverlay, hadOverlay);
    updateStageActive();
    updateRailSelection();
  }

  private void refreshHistoryInPlace() {
    if (historyBody == null) return;
    historyBody.removeAllViews();
    liveDistV = null;
    liveTimeV = null;
    liveAvgV = null;
    liveMaxV = null;
    liveOriginV = null;

    if (!trips.hasActiveTrip()) {
      TextView recBtn = mkText(13, pal.onAccent, ThemePalette.fontMono);
      recBtn.setSingleLine(true);
      recBtn.setText(getString(R.string.trip_start_rec).toUpperCase(Locale.getDefault()));
      recBtn.setPadding(dp(20), dp(11), dp(20), dp(11));
      recBtn.setBackground(pal.pressable(pal.accent, pal.accent, dp(10), dp(1)));
      recBtn.setOnClickListener(v -> {
        lastTripLoc = lastLoc;
        trips.startRecording(lastLoc);
        if (lastLoc != null && (trips.startPlace == null || trips.startPlace.isEmpty())) {
          maybeResolveStartPlace(lastLoc.getLatitude(), lastLoc.getLongitude());
        }
        updateTelemetryViews();
        refreshHistoryInPlace();
      });
      LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
      rlp.bottomMargin = dp(16);
      historyBody.addView(recBtn, rlp);
    } else {
      LinearLayout curCard = new LinearLayout(this);
      curCard.setOrientation(LinearLayout.VERTICAL);
      curCard.setBackground(pal.unifiedPanel(dp(18)));
      curCard.setPadding(dp(18), dp(14), dp(18), dp(14));

      // Single-line control bar: ● GRABANDO/PAUSADO left + Pausar/Reanudar, Descartar, Guardar right
      LinearLayout ctrlBar = new LinearLayout(this);
      ctrlBar.setOrientation(LinearLayout.HORIZONTAL);
      ctrlBar.setGravity(Gravity.CENTER_VERTICAL);
      ctrlBar.setPadding(0, 0, 0, dp(8));

      View stDot = new View(this);
      GradientDrawable sdg = new GradientDrawable();
      sdg.setShape(GradientDrawable.OVAL);
      sdg.setColor(trips.recording ? 0xFF38BDF8 : pal.textMuted);
      stDot.setBackground(sdg);
      LinearLayout.LayoutParams sdl = new LinearLayout.LayoutParams(dp(7), dp(7));
      sdl.rightMargin = dp(7);
      ctrlBar.addView(stDot, sdl);

      TextView statusLbl = mkText(11, trips.recording ? 0xFF38BDF8 : pal.textMuted, ThemePalette.fontMono);
      statusLbl.setLetterSpacing(0.12f);
      statusLbl.setSingleLine(true);
      statusLbl.setText(trips.recording ? R.string.trip_recording : R.string.trip_paused);
      ctrlBar.addView(statusLbl, new LinearLayout.LayoutParams(0, -2, 1));

      TextView pauseBtn = mkCompactActionBtn(
          getString(trips.recording ? R.string.trip_stop_rec : R.string.trip_resume_rec), true);
      pauseBtn.setOnClickListener(v -> {
        if (trips.recording) {
          trips.pauseRecording();
        } else {
          lastTripLoc = lastLoc;
          trips.startRecording(lastLoc);
        }
        updateTelemetryViews();
        refreshHistoryInPlace();
      });
      ctrlBar.addView(pauseBtn);

      TextView discardBtn = mkCompactActionBtn(getString(R.string.trip_discard), false);
      discardBtn.setOnClickListener(v -> {
        trips.discardCurrent();
        lastTripLoc = null;
        resolvingStartPlace = false;
        updateTelemetryViews();
        refreshHistoryInPlace();
      });
      LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
      dlp.leftMargin = dp(8);
      ctrlBar.addView(discardBtn, dlp);

      TextView saveBtn = mkCompactActionBtn(getString(R.string.trip_save_short), false);
      saveBtn.setOnClickListener(v -> {
        final TripStore.Record rec = trips.finishAndSave(lastLoc);
        if (rec == null) {
          Toast.makeText(this, R.string.trip_too_short_toast, Toast.LENGTH_SHORT).show();
          return;
        }
        lastTripLoc = null;
        resolvingStartPlace = false;
        Toast.makeText(this, R.string.trip_saved_toast, Toast.LENGTH_SHORT).show();
        updateTelemetryViews();
        refreshHistoryInPlace();
        if (rec.startPlace.isEmpty() && (rec.startLat != 0d || rec.startLon != 0d)) {
          resolvePlaceAsync(rec.startLat, rec.startLon, spName -> {
            trips.updateRecordPlaces(rec.id, spName, null);
            refreshHistoryInPlace();
          });
        }
        if (rec.endLat != 0d || rec.endLon != 0d) {
          resolvePlaceAsync(rec.endLat, rec.endLon, epName -> {
            trips.updateRecordPlaces(rec.id, null, epName);
            refreshHistoryInPlace();
          });
        }
      });
      LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, -2);
      slp.leftMargin = dp(8);
      ctrlBar.addView(saveBtn, slp);

      curCard.addView(ctrlBar);

      boolean hasOrigin = trips.startPlace != null && !trips.startPlace.isEmpty();
      liveOriginV = mkText(12, hasOrigin ? pal.textSecondary : pal.textMuted, ThemePalette.fontMono);
      liveOriginV.setSingleLine(true);
      liveOriginV.setEllipsize(TextUtils.TruncateAt.END);
      liveOriginV.setPadding(0, 0, 0, dp(8));
      liveOriginV.setText(hasOrigin ? trips.startPlace : getString(R.string.trip_gps_waiting));
      curCard.addView(liveOriginV);

      LinearLayout metricsRow = new LinearLayout(this);
      metricsRow.setOrientation(LinearLayout.HORIZONTAL);
      metricsRow.setPadding(0, dp(4), 0, 0);
      liveDistV = addMetricCol(metricsRow, getString(R.string.trip_dist), formatDistance(trips.tripM, false));
      liveTimeV = addMetricCol(metricsRow, getString(R.string.trip_time), formatDuration(trips.activeDurationMs()));
      liveAvgV = addMetricCol(metricsRow, getString(R.string.trip_avg), formatSpeed(trips.currentAvgKmh()));
      liveMaxV = addMetricCol(metricsRow, getString(R.string.trip_max), formatSpeedDecimal(trips.tripMaxKmh));
      curCard.addView(metricsRow);

      LinearLayout.LayoutParams curCardLp = new LinearLayout.LayoutParams(-1, -2);
      curCardLp.bottomMargin = dp(16);
      historyBody.addView(curCard, curCardLp);
    }

    ui.removeCallbacks(tripClockTick);
    if (trips.recording) ui.postDelayed(tripClockTick, 1000);

    final List<TripStore.Record> records = trips.loadHistory();
    if (records.isEmpty()) {
      TextView empty = mkText(12, pal.textMuted, ThemePalette.fontMono);
      empty.setText(R.string.trip_history_empty);
      empty.setPadding(dp(4), dp(18), dp(4), dp(12));
      historyBody.addView(empty);
    } else {
      SimpleDateFormat df = new SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault());
      for (final TripStore.Record r : records) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(13), dp(6), dp(13));
        row.setBackground(pal.pressable(Color.TRANSPARENT, Color.TRANSPARENT, dp(8), 0));
        row.setOnClickListener(v -> showRenameTripDialog(r));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);

        TextView title = mkText(14, pal.textPrimary, ThemePalette.fontMedium);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setText(r.displayTitle(df));
        left.addView(title);

        TextView meta = mkText(11, pal.textMuted, ThemePalette.fontMono);
        meta.setText(df.format(new Date(r.startedAt)) + " · "
            + getString(R.string.trip_row_meta, formatDuration(r.durationMs), formatSpeed(r.avgKmh), formatSpeed(r.maxKmh)));
        meta.setPadding(0, dp(3), 0, 0);
        left.addView(meta);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));

        TextView km = mkText(17, pal.textPrimary, ThemePalette.fontDisplay);
        km.setPadding(dp(12), 0, 0, 0);
        km.setText(formatDistance(r.meters, false));
        row.addView(km);

        historyBody.addView(row);
        historyBody.addView(mkHairline());
      }

      LinearLayout footerRow = new LinearLayout(this);
      footerRow.setGravity(Gravity.END);
      footerRow.setPadding(0, dp(14), 0, 0);
      TextView clearBtn = mkCompactActionBtn(getString(R.string.trip_clear_all), false);
      clearBtn.setOnClickListener(v -> showClearHistoryConfirmDialog());
      footerRow.addView(clearBtn);
      historyBody.addView(footerRow);
    }
  }

  private void showClearHistoryConfirmDialog() {
    AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(R.string.trip_clear_confirm_title)
        .setMessage(R.string.trip_clear_confirm_msg)
        .setPositiveButton(R.string.delete_all, (d, w) -> {
          trips.clearHistory();
          refreshHistoryInPlace();
        })
        .setNegativeButton(R.string.cancel, null)
        .create();
    dlg.setOnDismissListener(x -> immersive());
    dlg.show();
  }

  private TextView mkCompactActionBtn(String label, boolean primary) {
    TextView t = mkText(11, primary ? pal.onAccent : pal.textPrimary, ThemePalette.fontMono);
    t.setSingleLine(true);
    t.setText(label.toUpperCase(Locale.getDefault()));
    t.setPadding(dp(11), dp(6), dp(11), dp(6));
    t.setBackground(pal.pressable(primary ? pal.accent : pal.surfaceElevated,
        primary ? pal.accent : pal.hairline, dp(8), dp(1)));
    return t;
  }

  private void showRenameTripDialog(final TripStore.Record rec) {
    LinearLayout form = new LinearLayout(this);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(dp(24), dp(12), dp(24), 0);

    final EditText input = new EditText(this);
    input.setHint(R.string.trip_rename_hint);
    input.setText(rec.customName);
    input.setSingleLine(true);
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    form.addView(input);

    AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(R.string.trip_rename_title)
        .setView(form)
        .setPositiveButton(R.string.save, (d, w) -> {
          trips.renameRecord(rec.id, input.getText().toString().trim());
          refreshHistoryInPlace();
        })
        .setNegativeButton(R.string.cancel, null)
        .create();
    dlg.setOnDismissListener(x -> immersive());
    dlg.show();
  }

  private TextView addMetricCol(LinearLayout parent, String label, String val) {
    LinearLayout col = new LinearLayout(this);
    col.setOrientation(LinearLayout.VERTICAL);
    TextView l = mkText(10, pal.textMuted, ThemePalette.fontMono);
    l.setLetterSpacing(0.12f);
    l.setText(label);
    col.addView(l);
    TextView v = mkText(16, pal.textPrimary, ThemePalette.fontDisplay);
    v.setSingleLine(true);
    v.setPadding(0, dp(3), 0, 0);
    v.setText(val);
    col.addView(v);
    parent.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
    return v;
  }

  private void closeHistory() {
    ui.removeCallbacks(tripClockTick);
    if (historyOverlay == null) return;
    contentArea.removeView(historyOverlay);
    historyOverlay = null;
    updateStageActive();
    updateRailSelection();
    historyBody = null;
    liveDistV = null;
    liveTimeV = null;
    liveAvgV = null;
    liveMaxV = null;
    liveOriginV = null;
  }

  // ---------- Vehicle Edit Dialogs ----------

  private void showEditOdometerDialog() {
    LinearLayout form = new LinearLayout(this);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(dp(24), dp(12), dp(24), 0);

    String unit = mph ? "mi" : "km";
    double currentVal = vehicleOdoM / 1000d / (mph ? KM_PER_MI : 1d);
    final EditText input = new EditText(this);
    input.setHint(getString(R.string.odo_edit_hint, unit));
    input.setText(String.format(Locale.US, "%.1f", currentVal));
    input.setSingleLine(true);
    input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
    input.setSelection(input.getText().length());
    form.addView(input);

    AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(R.string.odo_edit_title)
        .setView(form)
        .setPositiveButton(R.string.save, (d, w) -> {
          try {
            String raw = input.getText().toString().trim().replace(',', '.');
            double v = Double.parseDouble(raw);
            if (!Double.isFinite(v) || v < 0d) throw new IllegalArgumentException();
            vehicleOdoM = v * 1000d * (mph ? KM_PER_MI : 1d);
            lastOdoLoc = lastLoc;
            saveVehicleStats(true);
            updateTelemetryViews();
            refreshSettingsInPlace();
          } catch (Exception e) {
            Toast.makeText(this, R.string.odo_invalid, Toast.LENGTH_SHORT).show();
          }
        })
        .setNegativeButton(R.string.cancel, null)
        .create();
    dlg.setOnDismissListener(x -> immersive());
    dlg.show();
  }

  private void showMaxSpeedDialog() {
    AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(R.string.set_vehicle_max_speed)
        .setMessage(getString(R.string.max_speed_dialog_msg, formatSpeedDecimal(vehicleMaxKmh)))
        .setPositiveButton(R.string.reset_to_zero, (d, w) -> {
          vehicleMaxKmh = 0f;
          saveVehicleStats(true);
          updateTelemetryViews();
          refreshSettingsInPlace();
        })
        .setNegativeButton(R.string.close, null)
        .create();
    dlg.setOnDismissListener(x -> immersive());
    dlg.show();
  }

  private void showEditCarDialog() {
    LinearLayout form = new LinearLayout(this);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(dp(24), dp(12), dp(24), 0);

    EditText name = new EditText(this);
    name.setHint(R.string.car_name_hint);
    name.setText(sp.getString("car_name", getString(R.string.car_default_name)));
    name.setSingleLine(true);
    name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
    form.addView(name);

    AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(R.string.car_edit_title)
        .setView(form)
        .setPositiveButton(R.string.save, (dlg, w) -> {
          sp.edit().putString("car_name", name.getText().toString().trim()).apply();
          refreshCarInfoText();
          refreshSettingsInPlace();
        })
        .setNegativeButton(R.string.cancel, null)
        .create();
    d.setOnDismissListener(x -> immersive());
    d.show();
  }

  private void showPhotoPickerDialog(boolean hasCustom) {
    AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(R.string.set_vehicle_photo)
        .setPositiveButton(R.string.car_choose_photo, (d, w) -> {
          Intent get = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
          try { startActivityForResult(get, REQ_PICK_PHOTO); } catch (Exception ignored) {}
        })
        .setNegativeButton(R.string.cancel, null);
    if (hasCustom) {
      b.setNeutralButton(R.string.car_reset_photo, (d, w) -> {
        new File(getFilesDir(), CAR_PHOTO_FILE).delete();
        loadCarBitmaps();
        refreshSettingsInPlace();
      });
    }
    AlertDialog dlg = b.create();
    dlg.setOnDismissListener(x -> immersive());
    dlg.show();
  }

  // ---------- Helpers ----------

  private TextView mkText(float spSize, int color, Typeface tf) {
    TextView t = new TextView(this);
    t.setTextSize(spSize);
    t.setTextColor(color);
    t.setTypeface(tf);
    return t;
  }

  private TextView mkActionBtn(String label, boolean primary) {
    TextView t = mkText(12, primary ? pal.onAccent : pal.textPrimary, ThemePalette.fontMono);
    t.setText(label.toUpperCase(Locale.getDefault()));
    t.setPadding(dp(14), dp(8), dp(14), dp(8));
    t.setBackground(pal.pressable(primary ? pal.accent : pal.surfaceElevated,
        primary ? pal.accent : pal.hairline, dp(8), dp(1)));
    return t;
  }

  private void clipRounded(View v, final float radiusPx) {
    v.setClipToOutline(true);
    v.setOutlineProvider(new ViewOutlineProvider() {
      @Override public void getOutline(View view, Outline outline) {
        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
      }
    });
  }

  private Intent launchIntent(String pkg, String act) {
    if (pkg == null) return null;
    PackageManager pm = getPackageManager();
    if (act != null && !act.isEmpty()) {
      Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(pkg, act);
      if (pm.resolveActivity(i, 0) != null) return i;
    }
    return pm.getLaunchIntentForPackage(pkg);
  }

  private boolean openApp(String pkg, String act) {
    Intent i = launchIntent(pkg, act);
    if (i == null) return false;
    startSafe(i);
    return true;
  }

  private void startSafe(Intent i) {
    try {
      i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      startActivity(i);
    } catch (Exception ignored) {}
  }

  private Drawable loadAppIcon(String pkg, String act) {
    try {
      Intent i = launchIntent(pkg, act);
      if (i != null) return getPackageManager().getActivityIcon(i);
      return getPackageManager().getApplicationIcon(pkg);
    } catch (Exception e) { return null; }
  }

  private void showRenameAppDialog(final AppItem item, final TextView lbl) {
    LinearLayout form = new LinearLayout(this);
    form.setOrientation(LinearLayout.VERTICAL);
    form.setPadding(dp(24), dp(12), dp(24), 0);

    final EditText input = new EditText(this);
    input.setHint(R.string.app_rename_hint);
    input.setText(item.label);
    input.setSingleLine(true);
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
    input.setSelection(input.getText().length());
    form.addView(input);

    AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(R.string.app_rename_title)
        .setView(form)
        .setPositiveButton(R.string.save, (d, w) -> {
          String next = input.getText().toString().trim();
          if (!next.isEmpty()) {
            sp.edit().putString("app_alias_" + item.pkg, next).apply();
            item.label = next;
            lbl.setText(next);
            cachedApps = null;
            preloadAppsAsync();
          }
        })
        .setNegativeButton(R.string.cancel, null);
    if (sp.contains("app_alias_" + item.pkg)) {
      b.setNeutralButton(R.string.remove_shortcut, (d, w) -> {
        sp.edit().remove("app_alias_" + item.pkg).apply();
        String orig = displayAppLabel(item.pkg, String.valueOf(item.info.loadLabel(getPackageManager())));
        item.label = orig;
        lbl.setText(orig);
        cachedApps = null;
        preloadAppsAsync();
      });
    }
    AlertDialog dlg = b.create();
    dlg.setOnDismissListener(x -> immersive());
    dlg.show();
  }

  private String appLabel(String pkg) {
    try {
      PackageManager pm = getPackageManager();
      return displayAppLabel(pkg, String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))));
    } catch (Exception e) { return displayAppLabel(pkg, pkg); }
  }

  private int dp(float v) {
    return Math.round(v * getResources().getDisplayMetrics().density);
  }
}
