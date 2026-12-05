package io.github.kesh2k.keshcar;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Recording-only GPS trip logger stored safely in app internal storage (files/trips.json)
 * backed by an append-only active log (files/trip_active.log) to survive sudden power/ACC cuts.
 */
final class TripStore {
  private static final long WAYPOINT_INTERVAL_MS = 20 * 60_000L;
  private static final long STALE_POWEROFF_MS = 10 * 60_000L;
  private static final int MAX_HISTORY = 80;
  private static final String ACTIVE_LOG = "trip_active.log";
  private static final String HISTORY_FILE = "trips.json";

  static final class Record {
    final long id;
    final long startedAt;
    final long endedAt;
    final float meters;
    final long durationMs;
    final float avgKmh;
    final float maxKmh;
    String customName;
    String startPlace;
    String endPlace;
    final double startLat, startLon, endLat, endLon;
    final List<double[]> waypoints;

    Record(long id, long startedAt, long endedAt, float meters, long durationMs,
           float avgKmh, float maxKmh, String customName, String startPlace, String endPlace,
           double startLat, double startLon, double endLat, double endLon,
           List<double[]> waypoints) {
      this.id = id;
      this.startedAt = startedAt;
      this.endedAt = endedAt;
      this.meters = meters;
      this.durationMs = durationMs;
      this.avgKmh = avgKmh;
      this.maxKmh = maxKmh;
      this.customName = customName == null ? "" : customName;
      this.startPlace = startPlace == null ? "" : startPlace;
      this.endPlace = endPlace == null ? "" : endPlace;
      this.startLat = startLat;
      this.startLon = startLon;
      this.endLat = endLat;
      this.endLon = endLon;
      this.waypoints = waypoints == null ? new ArrayList<>() : waypoints;
    }

    String displayTitle(SimpleDateFormat fallbackDf) {
      if (customName != null && !customName.trim().isEmpty()) return customName.trim();
      String s = startPlace == null ? "" : startPlace.trim();
      String e = endPlace == null ? "" : endPlace.trim();
      if (!s.isEmpty() && !e.isEmpty()) {
        return s.equalsIgnoreCase(e) ? s : (s + " - " + e);
      }
      if (!s.isEmpty()) return s;
      if (!e.isEmpty()) return e;
      if (startLat != 0d || startLon != 0d) {
        return String.format(Locale.US, "%.4f, %.4f", startLat, startLon);
      }
      return fallbackDf.format(new Date(startedAt));
    }
  }

  private final Context ctx;
  private final SharedPreferences sp;
  private final ExecutorService diskExec = Executors.newSingleThreadExecutor();

  float tripM, tripMaxKmh;
  long tripMs, tripStart, tripLastAt, lastWaypointAt, recResumedAt;
  boolean recording;
  double startLat, startLon, endLat, endLon;
  String startPlace = "";
  String waypointsJson = "[]";
  private boolean loaded;
  private long lastSavedAt;
  private long lastLogSyncAt;
  private List<Record> cachedHistory;

  TripStore(Context ctx) {
    this.ctx = ctx.getApplicationContext();
    this.sp = this.ctx.getSharedPreferences("home", Context.MODE_PRIVATE);
  }

  void load() {
    if (loaded) return;
    loaded = true;
    tripM = sp.getFloat("trip_m", 0f);
    tripMaxKmh = sp.getFloat("trip_max", 0f);
    tripMs = sp.getLong("trip_ms", 0L);
    tripStart = sp.getLong("trip_start", 0L);
    tripLastAt = sp.getLong("trip_last", 0L);
    lastWaypointAt = sp.getLong("trip_wp_at", 0L);
    recResumedAt = sp.getLong("trip_resumed_at", 0L);
    recording = sp.getBoolean("trip_rec", false);
    startLat = Double.longBitsToDouble(sp.getLong("trip_slat", 0L));
    startLon = Double.longBitsToDouble(sp.getLong("trip_slon", 0L));
    endLat = Double.longBitsToDouble(sp.getLong("trip_elat", 0L));
    endLon = Double.longBitsToDouble(sp.getLong("trip_elon", 0L));
    startPlace = sp.getString("trip_splace", "");
    waypointsJson = sp.getString("trip_wps", "[]");

    reconcileActiveLog();

    if (recording) {
      long lastTs = tripLastAt > 0L ? tripLastAt : recResumedAt;
      long now = System.currentTimeMillis();
      if (lastTs > 0L && now - lastTs > STALE_POWEROFF_MS) {
        if (recResumedAt > 0L && lastTs > recResumedAt) {
          tripMs += (lastTs - recResumedAt);
        }
        recording = false;
        recResumedAt = 0L;
        save();
      }
    }
  }

  private void reconcileActiveLog() {
    File f = new File(ctx.getFilesDir(), ACTIVE_LOG);
    if (!f.isFile() || f.length() == 0L) return;
    long logStart = 0L, logLastTs = 0L;
    float logMeters = 0f, logMax = 0f;
    double firstLat = 0d, firstLon = 0d, lastLat = 0d, lastLon = 0d;
    int rows = 0;
    try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
      String line;
      while ((line = br.readLine()) != null) {
        String[] p = line.split(",");
        if (p.length < 5) continue;
        long ts = Long.parseLong(p[0]);
        double lat = Double.parseDouble(p[1]);
        double lon = Double.parseDouble(p[2]);
        float m = Float.parseFloat(p[3]);
        float kmh = Float.parseFloat(p[4]);
        if (rows == 0) {
          logStart = ts;
          firstLat = lat;
          firstLon = lon;
        }
        if (m > 0f && m < 1200f) logMeters += m;
        if (kmh > logMax && kmh < 310f) logMax = kmh;
        logLastTs = ts;
        if (lat != 0d || lon != 0d) {
          lastLat = lat;
          lastLon = lon;
        }
        rows++;
      }
    } catch (Exception ignored) {}

    if (rows == 0) return;
    boolean changed = false;
    if (tripStart == 0L && logStart > 0L) {
      tripStart = logStart;
      changed = true;
    }
    if (startLat == 0d && startLon == 0d && (firstLat != 0d || firstLon != 0d)) {
      startLat = firstLat;
      startLon = firstLon;
      changed = true;
    }
    if (logLastTs > tripLastAt) {
      if (logMeters > tripM) tripM = logMeters;
      if (logMax > tripMaxKmh) tripMaxKmh = logMax;
      if (lastLat != 0d || lastLon != 0d) {
        endLat = lastLat;
        endLon = lastLon;
      }
      tripLastAt = logLastTs;
      changed = true;
    }
    if (changed) save();
  }

  private void appendLogLineAsync(long ts, double lat, double lon, float meters, float kmh, boolean forceSync) {
    final String row = String.format(Locale.US, "%d,%.6f,%.6f,%.2f,%.1f\n", ts, lat, lon, meters, kmh);
    diskExec.execute(() -> {
      File f = new File(ctx.getFilesDir(), ACTIVE_LOG);
      try (FileOutputStream out = new FileOutputStream(f, true)) {
        out.write(row.getBytes(StandardCharsets.UTF_8));
        out.flush();
        if (forceSync) out.getFD().sync();
      } catch (Exception ignored) {}
    });
  }

  private void deleteActiveLogAsync() {
    diskExec.execute(() -> {
      File f = new File(ctx.getFilesDir(), ACTIVE_LOG);
      if (f.exists()) f.delete();
    });
  }

  private SharedPreferences.Editor buildStateEditor() {
    lastSavedAt = System.currentTimeMillis();
    return sp.edit()
        .putFloat("trip_m", tripM)
        .putFloat("trip_max", tripMaxKmh)
        .putLong("trip_ms", tripMs)
        .putLong("trip_start", tripStart)
        .putLong("trip_last", tripLastAt)
        .putLong("trip_wp_at", lastWaypointAt)
        .putLong("trip_resumed_at", recResumedAt)
        .putBoolean("trip_rec", recording)
        .putLong("trip_slat", Double.doubleToRawLongBits(startLat))
        .putLong("trip_slon", Double.doubleToRawLongBits(startLon))
        .putLong("trip_elat", Double.doubleToRawLongBits(endLat))
        .putLong("trip_elon", Double.doubleToRawLongBits(endLon))
        .putString("trip_splace", startPlace == null ? "" : startPlace)
        .putString("trip_wps", waypointsJson == null ? "[]" : waypointsJson);
  }

  void save() {
    buildStateEditor().apply();
  }

  void saveImmediate() {
    buildStateEditor().commit();
  }

  boolean hasActiveTrip() {
    load();
    return recording || tripStart > 0L || tripM >= 1f || tripMs > 0L;
  }

  boolean isCurrentActive() {
    return hasActiveTrip();
  }

  void startRecording(Location initialLoc) {
    load();
    long now = System.currentTimeMillis();
    if (!recording) recResumedAt = now;
    recording = true;
    if (tripStart == 0L) tripStart = now;
    tripLastAt = now;
    double lat = 0d, lon = 0d;
    if (initialLoc != null) {
      lat = initialLoc.getLatitude();
      lon = initialLoc.getLongitude();
      if (startLat == 0d && startLon == 0d) {
        startLat = lat;
        startLon = lon;
        endLat = lat;
        endLon = lon;
        appendWaypoint(startLat, startLon, now);
      }
    }
    appendLogLineAsync(now, lat, lon, 0f, 0f, true);
    lastLogSyncAt = now;
    save();
  }

  void pauseRecording() {
    load();
    if (recording && recResumedAt > 0L) {
      tripMs += Math.max(0L, System.currentTimeMillis() - recResumedAt);
    }
    recResumedAt = 0L;
    recording = false;
    save();
  }

  long activeDurationMs() {
    load();
    long live = (recording && recResumedAt > 0L) ? Math.max(0L, System.currentTimeMillis() - recResumedAt) : 0L;
    return tripMs + live;
  }

  void discardCurrent() {
    load();
    recording = false;
    resetCurrent();
    deleteActiveLogAsync();
    saveImmediate();
  }

  void setStartPlace(String place) {
    load();
    if (place == null || place.trim().isEmpty()) return;
    startPlace = place.trim();
    save();
  }

  float currentAvgKmh() {
    long dur = activeDurationMs();
    if (dur < 3000L || tripM < 30f) return 0f;
    return (tripM / (dur / 1000f)) * 3.6f;
  }

  void addSample(Location loc, float meters, float secs, float kmh) {
    load();
    if (!recording) return;
    long now = System.currentTimeMillis();
    if (tripStart == 0L) tripStart = now;
    if (recResumedAt == 0L) recResumedAt = now;
    tripLastAt = now;

    boolean wpAdded = false;
    double lat = 0d, lon = 0d;
    if (loc != null) {
      lat = loc.getLatitude();
      lon = loc.getLongitude();
      if (startLat == 0d && startLon == 0d) {
        startLat = lat;
        startLon = lon;
        appendWaypoint(lat, lon, now);
        wpAdded = true;
      } else if (lastWaypointAt == 0L || now - lastWaypointAt >= WAYPOINT_INTERVAL_MS) {
        appendWaypoint(lat, lon, now);
        wpAdded = true;
      }
      endLat = lat;
      endLon = lon;
    }

    float acceptedMeters = (meters > 0f && meters < 1200f) ? meters : 0f;
    tripM += acceptedMeters;
    float acceptedKmh = (kmh > tripMaxKmh && kmh < 310f) ? kmh : 0f;
    if (acceptedKmh > tripMaxKmh) {
      tripMaxKmh = acceptedKmh;
    }

    boolean syncDue = wpAdded || (now - lastLogSyncAt >= 15_000L);
    if (syncDue) lastLogSyncAt = now;
    appendLogLineAsync(now, lat, lon, acceptedMeters, kmh, syncDue);
    if (wpAdded || now - lastSavedAt >= 15_000L) save();
  }

  Record finishAndSave(Location finalLoc) {
    load();
    long now = System.currentTimeMillis();
    if (finalLoc != null) {
      double lat = finalLoc.getLatitude();
      double lon = finalLoc.getLongitude();
      if (startLat == 0d && startLon == 0d) {
        startLat = lat;
        startLon = lon;
      }
      endLat = lat;
      endLon = lon;
      appendWaypoint(lat, lon, now);
    }

    long dur = activeDurationMs();
    if (tripM < 1f && dur < 2_000L && startLat == 0d) {
      return null;
    }

    float avg = (dur >= 3000L && tripM >= 30f) ? (tripM / (dur / 1000f)) * 3.6f : 0f;
    long start = tripStart > 0L ? tripStart : Math.max(0L, now - dur);
    long end = Math.max(start, now);
    Record rec = new Record(
        start, start, end, tripM, dur, avg, tripMaxKmh,
        "", startPlace, "",
        startLat, startLon, endLat, endLon,
        parseWaypoints(waypointsJson));

    List<Record> list = loadHistory();
    list.add(0, rec);
    while (list.size() > MAX_HISTORY) list.remove(list.size() - 1);
    saveHistory(list);

    recording = false;
    resetCurrent();
    deleteActiveLogAsync();
    saveImmediate();
    return rec;
  }

  void updateRecordPlaces(long id, String newStartPlace, String newEndPlace) {
    List<Record> list = loadHistory();
    boolean changed = false;
    for (Record r : list) {
      if (r.id == id) {
        if (newStartPlace != null && !newStartPlace.trim().isEmpty()) {
          r.startPlace = newStartPlace.trim();
          changed = true;
        }
        if (newEndPlace != null && !newEndPlace.trim().isEmpty()) {
          r.endPlace = newEndPlace.trim();
          changed = true;
        }
        break;
      }
    }
    if (changed) saveHistory(list);
  }

  void renameRecord(long id, String newName) {
    List<Record> list = loadHistory();
    boolean changed = false;
    for (Record r : list) {
      if (r.id == id) {
        r.customName = newName == null ? "" : newName.trim();
        changed = true;
        break;
      }
    }
    if (changed) saveHistory(list);
  }

  private void resetCurrent() {
    tripM = 0f;
    tripMs = 0L;
    tripMaxKmh = 0f;
    tripStart = 0L;
    tripLastAt = 0L;
    lastWaypointAt = 0L;
    recResumedAt = 0L;
    startLat = 0d;
    startLon = 0d;
    endLat = 0d;
    endLon = 0d;
    startPlace = "";
    waypointsJson = "[]";
  }

  private void appendWaypoint(double lat, double lon, long ts) {
    try {
      JSONArray arr = new JSONArray(waypointsJson == null ? "[]" : waypointsJson);
      JSONArray pt = new JSONArray();
      pt.put(lat);
      pt.put(lon);
      pt.put(ts);
      arr.put(pt);
      waypointsJson = arr.toString();
      lastWaypointAt = ts;
    } catch (Exception ignored) {}
  }

  private static List<double[]> parseWaypoints(String raw) {
    List<double[]> out = new ArrayList<>();
    try {
      JSONArray arr = new JSONArray(raw == null ? "[]" : raw);
      for (int i = 0; i < arr.length(); i++) {
        JSONArray pt = arr.optJSONArray(i);
        if (pt != null && pt.length() >= 3) {
          out.add(new double[]{pt.optDouble(0), pt.optDouble(1), pt.optDouble(2)});
        }
      }
    } catch (Exception ignored) {}
    return out;
  }

  List<Record> loadHistory() {
    if (cachedHistory != null) {
      return new ArrayList<>(cachedHistory);
    }
    List<Record> out = new ArrayList<>();
    File f = new File(ctx.getFilesDir(), HISTORY_FILE);
    if (!f.isFile()) {
      cachedHistory = new ArrayList<>();
      return out;
    }
    try (FileInputStream in = new FileInputStream(f);
         ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
      byte[] chunk = new byte[4096];
      int n;
      while ((n = in.read(chunk)) > 0 && bos.size() < 1024 * 1024) {
        bos.write(chunk, 0, n);
      }
      JSONArray arr = new JSONArray(new String(bos.toByteArray(), StandardCharsets.UTF_8));
      for (int i = 0; i < arr.length(); i++) {
        JSONObject o = arr.getJSONObject(i);
        long start = o.optLong("s");
        long id = o.optLong("id", start);
        List<double[]> wps = new ArrayList<>();
        JSONArray wArr = o.optJSONArray("w");
        if (wArr != null) {
          for (int j = 0; j < wArr.length(); j++) {
            JSONArray pt = wArr.optJSONArray(j);
            if (pt != null && pt.length() >= 3) {
              wps.add(new double[]{pt.optDouble(0), pt.optDouble(1), pt.optDouble(2)});
            }
          }
        }
        out.add(new Record(
            id, start, o.optLong("e"),
            (float) o.optDouble("m"), o.optLong("d"),
            (float) o.optDouble("a"), (float) o.optDouble("x"),
            o.optString("cn", ""), o.optString("sp", ""), o.optString("ep", ""),
            o.optDouble("slat", 0d), o.optDouble("slon", 0d),
            o.optDouble("elat", 0d), o.optDouble("elon", 0d),
            wps));
      }
      cachedHistory = new ArrayList<>(out);
    } catch (Exception ignored) {
      File bak = new File(ctx.getFilesDir(), HISTORY_FILE + ".bak");
      if (bak.exists()) bak.delete();
      f.renameTo(bak);
      cachedHistory = new ArrayList<>();
    }
    return out;
  }

  void clearHistory() {
    cachedHistory = new ArrayList<>();
    diskExec.execute(() -> {
      File f = new File(ctx.getFilesDir(), HISTORY_FILE);
      if (f.exists()) f.delete();
    });
  }

  private void saveHistory(List<Record> list) {
    final List<Record> snapshot = new ArrayList<>(list);
    cachedHistory = new ArrayList<>(snapshot);
    diskExec.execute(() -> {
      try {
        JSONArray arr = new JSONArray();
        for (Record r : snapshot) {
          JSONObject o = new JSONObject();
          o.put("id", r.id);
          o.put("s", r.startedAt);
          o.put("e", r.endedAt);
          o.put("m", r.meters);
          o.put("d", r.durationMs);
          o.put("a", r.avgKmh);
          o.put("x", r.maxKmh);
          if (!r.customName.isEmpty()) o.put("cn", r.customName);
          if (!r.startPlace.isEmpty()) o.put("sp", r.startPlace);
          if (!r.endPlace.isEmpty()) o.put("ep", r.endPlace);
          if (r.startLat != 0d || r.startLon != 0d) {
            o.put("slat", r.startLat);
            o.put("slon", r.startLon);
          }
          if (r.endLat != 0d || r.endLon != 0d) {
            o.put("elat", r.endLat);
            o.put("elon", r.endLon);
          }
          if (!r.waypoints.isEmpty()) {
            JSONArray wArr = new JSONArray();
            for (double[] pt : r.waypoints) {
              JSONArray p = new JSONArray();
              p.put(pt[0]);
              p.put(pt[1]);
              p.put((long) pt[2]);
              wArr.put(p);
            }
            o.put("w", wArr);
          }
          arr.put(o);
        }
        byte[] payload = arr.toString().getBytes(StandardCharsets.UTF_8);
        File target = new File(ctx.getFilesDir(), HISTORY_FILE);
        File tmp = new File(ctx.getFilesDir(), HISTORY_FILE + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
          out.write(payload);
          out.flush();
          out.getFD().sync();
        }
        if (!tmp.renameTo(target)) {
          try (FileOutputStream out = new FileOutputStream(target)) {
            out.write(payload);
            out.flush();
            out.getFD().sync();
          }
          tmp.delete();
        }
      } catch (Exception ignored) {}
    });
  }
}
