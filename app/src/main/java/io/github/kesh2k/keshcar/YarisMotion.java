package io.github.kesh2k.keshcar;

/** Time-based camera state. Speed readout continues to follow the incoming samples. */
final class YarisMotion {
  static final long NO_DEADLINE = Long.MAX_VALUE;
  private static final float START_KMH = 10f;
  private static final float PARK_KMH = 2f;
  private static final long START_HOLD_MS = 3000;
  private static final long PARK_HOLD_MS = 2500;
  private static final long GPS_FRESH_MS = 2400;
  private static final long DEPARTURE_MS = 1744;
  private static final long PARKING_MS = 1520;
  private static final float SPEED_EPSILON = 0.4f;

  private float targetKmh;
  private float cameraKmh = Float.NaN;
  private float gaugeKmh;
  private float progress;
  private float transitionFrom;
  private float roadPhase;
  private float windPhase;
  private boolean driving;
  private boolean demo;
  private boolean syncOnFreshGps = true;
  private long confirmationAt = NO_DEADLINE;
  private long gpsExpiresAt = NO_DEADLINE;
  private long transitionStart;
  private long transitionDuration;
  private long lastFrame = -1;

  void setDemoSpeedKmh(float kmh, long now) {
    updateInput(kmh, kmh, true, NO_DEADLINE, now);
  }

  void setGpsSpeedKmh(float displayKmh, float gpsKmh, long ageMs, long now, boolean visible) {
    boolean fresh = Float.isFinite(gpsKmh) && gpsKmh >= 0f && ageMs >= 0 && ageMs < GPS_FRESH_MS;
    if (!fresh && demo) {
      // The demo's 0 step can settle the camera even before the first usable GPS fix.
      updateInput(displayKmh, 0f, true, NO_DEADLINE, now);
      return;
    }
    updateInput(displayKmh, fresh ? gpsKmh : Float.NaN, false,
        fresh ? now + GPS_FRESH_MS - ageMs : NO_DEADLINE, now);
    if (fresh && (syncOnFreshGps || !visible)) {
      // The start or stop may already have happened while the dashboard was hidden.
      if (qualifies()) driving = !driving;
      finishTransition();
      confirmationAt = NO_DEADLINE;
      syncOnFreshGps = false;
    }
  }

  private void updateInput(float displayKmh, float trustedKmh, boolean simulated, long expiresAt, long now) {
    boolean wasIdle = !needsFrames();
    if (demo != simulated || now >= gpsExpiresAt) confirmationAt = NO_DEADLINE;
    demo = simulated;
    targetKmh = Float.isFinite(displayKmh) ? Math.max(0f, Math.min(320f, displayKmh)) : 0f;
    cameraKmh = trustedKmh;
    gpsExpiresAt = expiresAt;
    updateConfirmation(now);
    if (wasIdle) lastFrame = now;
  }

  void restore(float kmh, boolean driving) {
    this.demo = true;
    this.targetKmh = kmh;
    this.cameraKmh = kmh;
    this.gaugeKmh = kmh;
    this.driving = driving;
    finishTransition();
  }

  void resume(long now) {
    lastFrame = now;
    confirmationAt = NO_DEADLINE;
    updateConfirmation(now);
  }

  void suspend() {
    confirmationAt = NO_DEADLINE;
    finishTransition();
    if (!demo) {
      cameraKmh = Float.NaN;
      gpsExpiresAt = NO_DEADLINE;
    }
    syncOnFreshGps = true;
    lastFrame = -1;
  }

  void finishTransition() {
    progress = driving ? 1f : 0f;
    transitionDuration = 0;
  }

  private boolean qualifies() {
    return driving ? cameraKmh <= PARK_KMH : cameraKmh >= START_KMH;
  }

  private void updateConfirmation(long now) {
    if (!qualifies()) {
      confirmationAt = NO_DEADLINE;
    } else if (confirmationAt == NO_DEADLINE) {
      confirmationAt = now + (driving ? PARK_HOLD_MS : START_HOLD_MS);
    }
  }

  private void startTransition(long now) {
    float remaining = Math.abs((driving ? 1f : 0f) - progress);
    transitionFrom = progress;
    transitionStart = now;
    transitionDuration = remaining == 0f ? 0 : Math.max(180, Math.round(remaining * (driving ? DEPARTURE_MS : PARKING_MS)));
  }

  void advance(long now, boolean animateTransition) {
    float elapsed = lastFrame < 0 ? 0f : Math.max(0, Math.min(100, now - lastFrame)) / 1000f;
    lastFrame = now;

    gaugeKmh += (targetKmh - gaugeKmh) * Math.min(1f, elapsed * 4.5f);
    if (Math.abs(targetKmh - gaugeKmh) < SPEED_EPSILON) gaugeKmh = targetKmh;
    if (transitionDuration != 0) {
      float fraction = Math.min(1f, (now - transitionStart) / (float) transitionDuration);
      float eased = fraction * fraction * (3f - 2f * fraction);
      progress = transitionFrom + ((driving ? 1f : 0f) - transitionFrom) * eased;
      if (fraction == 1f) transitionDuration = 0;
    }
    if (now >= gpsExpiresAt) {
      cameraKmh = Float.NaN;
      gpsExpiresAt = NO_DEADLINE;
      confirmationAt = NO_DEADLINE;
    }
    if (now >= confirmationAt) {
      confirmationAt = NO_DEADLINE;
      driving = !driving;
      if (animateTransition) startTransition(now);
      else finishTransition();
    }
    if (roadIsMoving()) {
      float u = Math.max(0f, Math.min(1f, gaugeKmh / 130f));
      float extra = Math.max(0f, Math.min(0.6f, (gaugeKmh - 130f) / 100f));
      float curve = (float) Math.pow(u, 0.72);
      float roadRate = 1.05f + 4.45f * curve + 1.4f * extra;
      float windRate = 0.95f + 3.25f * curve + 1.0f * extra;
      roadPhase = (roadPhase + elapsed * roadRate) % 1f;
      windPhase = (windPhase + elapsed * windRate) % 1f;
    } else if (progress == 0f && transitionDuration == 0) {
      roadPhase = 0f;
      windPhase = 0f;
    }
  }

  boolean isConfirmingTransition() { return confirmationAt != NO_DEADLINE; }
  boolean isInTransition() { return transitionDuration != 0; }

  boolean needsFrames() {
    return transitionDuration != 0 || gaugeKmh != targetKmh || roadIsMoving();
  }

  private boolean roadIsMoving() {
    return progress > 0.01f && Float.isFinite(cameraKmh) && gaugeKmh > SPEED_EPSILON;
  }

  long nextDeadline() { return Math.min(confirmationAt, gpsExpiresAt); }
  float gaugeKmh() { return gaugeKmh; }
  float progress() { return progress; }
  float roadPhase() { return roadPhase; }
  float windPhase() { return windPhase; }
  boolean isDriving() { return driving; }
  boolean isSettledParked() { return !driving && progress == 0f && transitionDuration == 0; }
}
