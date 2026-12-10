package me.jxl.kiosk.plugins.seasonal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import java.util.Random;

final class SeasonalOverlayView extends View {
    enum SeasonMode {
        NONE,
        SNOW,
        LEAVES,
        HALLOWEEN,
        FIREWORKS,
        EASTER,
        BIRTHDAY
    }

    private static final int PARTICLE_COUNT = 140;
    private static final int LANDING_COUNT = 36;
    private static final int TOP_BALLOON_COUNT = 14;
    private static final int BURST_SPARK_COUNT = 120;
    private static final long FRAME_MIN_MS = 33L;

    private static final int[][] FIREWORK_PALETTES = new int[][] {
        new int[] { Color.rgb(255, 232, 92), Color.rgb(255, 195, 45), Color.rgb(255, 250, 190), Color.rgb(255, 150, 40) },
        new int[] { Color.rgb(80, 235, 255), Color.rgb(120, 180, 255), Color.rgb(215, 250, 255), Color.rgb(70, 255, 210) },
        new int[] { Color.rgb(255, 95, 185), Color.rgb(255, 165, 220), Color.rgb(225, 110, 255), Color.rgb(255, 235, 245) },
        new int[] { Color.rgb(120, 255, 120), Color.rgb(210, 255, 90), Color.rgb(80, 245, 175), Color.rgb(245, 255, 180) },
        new int[] { Color.rgb(255, 130, 65), Color.rgb(255, 220, 80), Color.rgb(255, 85, 95), Color.rgb(255, 245, 160) }
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ovalBounds = new RectF();
    private final Path shapePath = new Path();
    private final Random rng = new Random(20261225L);

    private final float[] x = new float[PARTICLE_COUNT];
    private final float[] y = new float[PARTICLE_COUNT];
    private final float[] vxDpPerSec = new float[PARTICLE_COUNT];
    private final float[] vyDpPerSec = new float[PARTICLE_COUNT];
    private final float[] ageSec = new float[PARTICLE_COUNT];
    private final float[] lifeSec = new float[PARTICLE_COUNT];
    private final float[] sparkDelaySec = new float[PARTICLE_COUNT];
    private final float[] baseSizeDp = new float[PARTICLE_COUNT];
    private final float[] phase = new float[PARTICLE_COUNT];
    private final int[] alpha = new int[PARTICLE_COUNT];
    private final int[] paletteIndex = new int[PARTICLE_COUNT];
    private final int[] shapeVariant = new int[PARTICLE_COUNT];

    private final float[] landX = new float[LANDING_COUNT];
    private final float[] landSizeDp = new float[LANDING_COUNT];
    private final int[] landPalette = new int[LANDING_COUNT];

    private final float[] topBalloonX = new float[TOP_BALLOON_COUNT];
    private final float[] topBalloonYOffset = new float[TOP_BALLOON_COUNT];
    private final float[] topBalloonSizeDp = new float[TOP_BALLOON_COUNT];
    private final int[] topBalloonColor = new int[TOP_BALLOON_COUNT];

    private float density = 1f;
    private long lastDrawMs = 0L;
    private SeasonMode mode = SeasonMode.SNOW;
    private float sizeScale = 1.0f;
    private float balloonSizeScale = 1.0f;
    private boolean landingPileEnabled = false;
    private int activeParticleCount = 140;
    private boolean balloonTopGatherEnabled = false;
    private boolean nightMode = false;
    private int nightTint = Color.WHITE;

    private int fireworkPhase = 0;
    private float fireworkTimerSec = 0f;
    private float rocketX = 0.5f;
    private float rocketY = 1.04f;
    private float rocketTargetX = 0.5f;
    private float rocketTargetY = 0.30f;
    private int currentPaletteIdx = 0;
    private float nextFireworkDelaySec = 1.65f;
    private final boolean[] easterSettled = new boolean[PARTICLE_COUNT];
    private final float[] easterRestSec = new float[PARTICLE_COUNT];
    private final float[] easterSpawnDelaySec = new float[PARTICLE_COUNT];
    private final float[] easterTiltDeg = new float[PARTICLE_COUNT];
    private final float[] easterRollSec = new float[PARTICLE_COUNT];
    private final boolean[] easterCollected = new boolean[PARTICLE_COUNT];
    private float bunnyX = -0.18f;
    private float bunnyDirection = 1f;
    private float bunnyPauseSec = 5f;
    private boolean bunnyActive = false;
    private boolean bunnyCarrying = false;
    SeasonalOverlayView(Context context) {
        super(context);
        density = Math.max(1f, context.getResources().getDisplayMetrics().density);
        paint.setStyle(Paint.Style.FILL);
        accentPaint.setStyle(Paint.Style.STROKE);
        accentPaint.setStrokeWidth(Math.max(1.5f, density * 1.4f));

        for (int i = 0; i < PARTICLE_COUNT; i++) {
            baseSizeDp[i] = 2.8f + rng.nextFloat() * 3.4f;
            phase[i] = rng.nextFloat() * (float) (Math.PI * 2);
            alpha[i] = 175 + rng.nextInt(80);
            paletteIndex[i] = rng.nextInt(4);
            shapeVariant[i] = rng.nextInt(3);
            resetParticle(i, true);
        }

        for (int j = 0; j < LANDING_COUNT; j++) {
            landX[j] = rng.nextFloat();
            landSizeDp[j] = 2.0f + rng.nextFloat() * 2.5f;
            landPalette[j] = rng.nextInt(4);
        }

        int[] bPalette = new int[] {
            Color.rgb(255, 82, 132),
            Color.rgb(52, 188, 255),
            Color.rgb(255, 202, 40),
            Color.rgb(122, 222, 92),
            Color.rgb(186, 104, 255)
        };
        for (int k = 0; k < TOP_BALLOON_COUNT; k++) {
            topBalloonX[k] = (k + 0.5f) / TOP_BALLOON_COUNT + (rng.nextFloat() - 0.5f) * 0.04f;
            topBalloonYOffset[k] = 0.03f + rng.nextFloat() * 0.055f;
            topBalloonSizeDp[k] = 13f + rng.nextFloat() * 5f;
            topBalloonColor[k] = bPalette[k % bPalette.length];
        }
    }

    private void startNewFireworkCycle(boolean initialReady) {
        currentPaletteIdx = (currentPaletteIdx + 1 + rng.nextInt(FIREWORK_PALETTES.length - 1)) % FIREWORK_PALETTES.length;
        rocketTargetX = 0.08f + rng.nextFloat() * 0.84f;
        rocketTargetY = 0.12f + rng.nextFloat() * 0.34f;
        rocketX = rocketTargetX + (rng.nextFloat() - 0.5f) * 0.08f;
        rocketY = 1.05f;
        fireworkTimerSec = 0f;
        fireworkPhase = initialReady ? 2 : 0;
        if (fireworkPhase == 2) {
            rocketX = rocketTargetX;
            rocketY = rocketTargetY;
            triggerBurstSparks();
        }
    }

    private void triggerBurstSparks() {
        for (int i = 0; i < PARTICLE_COUNT; i++) {
            if (i < BURST_SPARK_COUNT) {
                double angle = (Math.PI * 2.0 * i) / BURST_SPARK_COUNT + (rng.nextDouble() - 0.5) * 0.035;
                float speed = 95f + rng.nextFloat() * 145f;
                x[i] = rocketX;
                y[i] = rocketY;
                vxDpPerSec[i] = (float) Math.cos(angle) * speed;
                vyDpPerSec[i] = (float) Math.sin(angle) * speed - 20f;
                sparkDelaySec[i] = rng.nextFloat() * 0.12f;
                ageSec[i] = 0f;
                lifeSec[i] = 1.85f + rng.nextFloat() * 0.85f;
                paletteIndex[i] = i % 4;
            } else {
                ageSec[i] = 99f;
                lifeSec[i] = 1f;
            }
        }
    }

    private void resetParticle(int i, boolean initialScatter) {
        easterSettled[i] = false;
        easterRestSec[i] = 0f;
        easterSpawnDelaySec[i] = 0f;
        easterTiltDeg[i] = 0f;
        easterRollSec[i] = 0f;
        easterCollected[i] = false;
        if (mode == SeasonMode.FIREWORKS) {
            ageSec[i] = 99f;
            lifeSec[i] = 1f;
            return;
        }

        if (mode == SeasonMode.EASTER) {
            x[i] = 0.06f + rng.nextFloat() * 0.88f;
            y[i] = -0.12f;
            ageSec[i] = 0f;
            lifeSec[i] = 30f;
            vxDpPerSec[i] = (rng.nextFloat() - 0.5f) * 16f;
            vyDpPerSec[i] = 12f + rng.nextFloat() * 12f;
            easterSpawnDelaySec[i] = initialScatter
               ? rng.nextFloat() * 5f
               : 7f + rng.nextFloat() * 6f;
            return;
        }

        if (mode == SeasonMode.BIRTHDAY && i % 4 == 0) {
            x[i] = rng.nextFloat();
            y[i] = initialScatter ? rng.nextFloat() : 1.12f;
            ageSec[i] = 0f;
            lifeSec[i] = 11f;
            vxDpPerSec[i] = (rng.nextBoolean() ? 1f : -1f) * (8f + rng.nextFloat() * 10f);
            vyDpPerSec[i] = -(22f + rng.nextFloat() * 18f);
            return;
        }

        x[i] = rng.nextFloat();
        y[i] = initialScatter ? rng.nextFloat() : -0.06f;
        ageSec[i] = 0f;
        lifeSec[i] = 8f;
        float baseFall = 20f + rng.nextFloat() * 28f;
        float baseDrift = 10f + rng.nextFloat() * 16f;
        if (mode == SeasonMode.LEAVES) {
            baseFall *= 0.75f;
            baseDrift *= 1.15f;
        } else if (mode == SeasonMode.HALLOWEEN) {
            baseFall *= 1.15f;
            baseDrift *= 1.35f;
        } else if (mode == SeasonMode.EASTER) {
            baseFall *= 0.45f;
            baseDrift *= 0.65f;
        } else if (mode == SeasonMode.BIRTHDAY) {
            baseFall *= 1.25f;
            baseDrift *= 1.7f;
        }
        vxDpPerSec[i] = (rng.nextBoolean() ? 1f : -1f) * baseDrift;
        vyDpPerSec[i] = baseFall;
    }

    void setSeasonMode(SeasonMode nextMode) {
        if (nextMode == null) nextMode = SeasonMode.NONE;
        if (this.mode != nextMode) {
            this.mode = nextMode;
            if (nextMode == SeasonMode.FIREWORKS) {
                startNewFireworkCycle(false);
            }
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                resetParticle(i, true);
            }
            postInvalidateOnAnimation();
        }
    }

    void setSizeScale(float scale) {
        if (scale <= 0.1f) scale = 1.0f;
        if (Math.abs(this.sizeScale - scale) > 0.01f) {
            this.sizeScale = scale;
            postInvalidateOnAnimation();
        }
    }

    void setBalloonSizeScale(float scale) {
        if (scale <= 0.1f) scale = 1.0f;
        if (Math.abs(this.balloonSizeScale - scale) > 0.01f) {
            this.balloonSizeScale = scale;
            postInvalidateOnAnimation();
        }
    }

    void setParticleCount(int count) {
        int safe = Math.max(10, Math.min(PARTICLE_COUNT, count));
        if (activeParticleCount != safe) {
            activeParticleCount = safe;
            postInvalidateOnAnimation();
        }
    }

    void setLandingPileEnabled(boolean enabled) {
        if (this.landingPileEnabled != enabled) {
            this.landingPileEnabled = enabled;
            postInvalidateOnAnimation();
        }
    }

    void setBalloonTopGatherEnabled(boolean enabled) {
        if (this.balloonTopGatherEnabled != enabled) {
            this.balloonTopGatherEnabled = enabled;
            postInvalidateOnAnimation();
        }
    }

    void setNightAppearance(boolean night, int color) {
        nightMode = night;
        nightTint = (color == 0) ? Color.WHITE : color;
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || mode == SeasonMode.NONE) return;

        long now = SystemClock.uptimeMillis();
        float dt = (lastDrawMs == 0L) ? 0.016f : Math.min(0.1f, (now - lastDrawMs) / 1000f);
        lastDrawMs = now;
        float timeSec = now / 1000f;
        float dimFactor = nightMode ? 0.55f : 1.0f;

        if (landingPileEnabled && mode != SeasonMode.FIREWORKS) {
            drawLandingStrip(canvas, w, h, dimFactor);
        }

        if (mode == SeasonMode.BIRTHDAY && balloonTopGatherEnabled) {
            drawTopBalloonGather(canvas, w, h, timeSec, dimFactor);
        }

        if (mode == SeasonMode.FIREWORKS) {
            drawFireworks(canvas, w, h, dt, dimFactor);
        } else {
            for (int i = 0; i < activeParticleCount; i++) {
                if ((mode == SeasonMode.HALLOWEEN || mode == SeasonMode.EASTER) && i % 2 != 0) continue;
                if (mode == SeasonMode.EASTER && easterSpawnDelaySec[i] > 0f) {
                    easterSpawnDelaySec[i] -= dt;
                    continue;
                }
                ageSec[i] += dt;
                if (mode == SeasonMode.EASTER) {
                    if (easterCollected[i]) {
                        continue;
                    } else if (!easterSettled[i]) {
                        vyDpPerSec[i] += 175f * dt;
                        vxDpPerSec[i] *= (1f - 0.42f * dt);
                        x[i] += (vxDpPerSec[i] * density * dt) / w;
                        y[i] += (vyDpPerSec[i] * density * dt) / h;

                        float eggRadius = effectiveRadiusPx(i);
                        float landingY = 1f - (eggRadius * 0.92f) / h;
                        if (y[i] >= landingY) {
                            if (!landingPileEnabled) {
                                resetParticle(i, false);
                                continue;
                            }
                            y[i] = landingY;
                            vyDpPerSec[i] = 0f;
                            easterSettled[i] = true;
                            easterTiltDeg[i] = (rng.nextBoolean() ? 1f : -1f) * (72f + rng.nextFloat() * 18f);
                            easterRollSec[i] = 0.9f + rng.nextFloat() * 0.45f;
                            vxDpPerSec[i] = (rng.nextBoolean() ? 1f : -1f) * (10f + rng.nextFloat() * 12f);
                            easterRestSec[i] = 18f + rng.nextFloat() * 12f;
                        }
                    } else {
                        if (easterRollSec[i] > 0f) {
                            float rollStep = Math.min(dt, easterRollSec[i]);
                            x[i] += (vxDpPerSec[i] * density * rollStep) / w;
                            easterTiltDeg[i] *= (1f - 1.8f * rollStep);
                            vxDpPerSec[i] *= (1f - 2.2f * rollStep);
                            easterRollSec[i] -= rollStep;
                            if (x[i] < 0.04f || x[i] > 0.96f) {
                                x[i] = Math.max(0.04f, Math.min(0.96f, x[i]));
                                vxDpPerSec[i] = 0f;
                            }
                        } else {
                            easterTiltDeg[i] = (easterTiltDeg[i] < 0f ? -1f : 1f) * 90f;
                            easterRestSec[i] -= dt;
                            if (easterRestSec[i] <= 0f) {
                                resetParticle(i, false);
                                continue;
                            }
                        }
                    }
                } else if (mode == SeasonMode.BIRTHDAY && i % 4 == 0) {
                    float swayWave = (float) Math.sin(timeSec * 1.4f + phase[i]);
                    x[i] += ((vxDpPerSec[i] * swayWave) * density * dt) / w;
                    y[i] += (vyDpPerSec[i] * density * dt) / h;
                    if (y[i] < -0.18f) {
                        resetParticle(i, false);
                    }
                    if (x[i] < -0.1f) x[i] = 1.1f;
                    else if (x[i] > 1.1f) x[i] = -0.1f;
                } else if (mode == SeasonMode.HALLOWEEN) {
                    float sway = (float) Math.sin(timeSec * 1.5f + phase[i]);

                    if (shapeVariant[i] == 1) {
                        // Bats: faster, darting movement
                        float dart = (float) Math.sin(timeSec * 5f + phase[i]);
                        x[i] += ((vxDpPerSec[i] * 1.8f + dart * 24f) * density * dt) / w;
                        y[i] += ((vyDpPerSec[i] * 0.55f
                                + (float) Math.cos(timeSec * 4f + phase[i]) * 14f)
                                * density * dt) / h;
                    } else if (shapeVariant[i] == 2) {
                        // Ghosts: slow, floating movement
                        x[i] += ((vxDpPerSec[i] * 0.45f + sway * 7f) * density * dt) / w;
                        y[i] += ((vyDpPerSec[i] * 0.45f
                                + (float) Math.sin(timeSec * 1.8f + phase[i]) * 12f)
                                * density * dt) / h;
                    } else {
                        // Pumpkins: heavier, gently swaying fall
                        x[i] += ((vxDpPerSec[i] * 0.35f + sway * 3f) * density * dt) / w;
                        y[i] += (vyDpPerSec[i] * 0.7f * density * dt) / h;
                    }

                    if (y[i] > 1.06f) {
                        resetParticle(i, false);
                    }
                    if (x[i] < -0.1f) x[i] = 1.1f;
                    else if (x[i] > 1.1f) x[i] = -0.1f;

                } else {
                if (mode == SeasonMode.LEAVES) {
                    float sway = (float) Math.sin(timeSec * 0.85f + phase[i]);
                    float flutter = (float) Math.sin(timeSec * 2.1f + phase[i] * 1.4f);

                    x[i] += ((vxDpPerSec[i] * sway + flutter * 7f) * density * dt) / w;
                    y[i] += (vyDpPerSec[i] * 0.8f * density * dt) / h;
                } else {
                    float swayWave = (float) Math.cos(timeSec * 1.7f + phase[i]);
                    x[i] += ((vxDpPerSec[i] * swayWave) * density * dt) / w;
                    y[i] += (vyDpPerSec[i] * density * dt) / h;
                }
                    if (y[i] > 1.06f) {
                        resetParticle(i, false);
                    }
                    if (x[i] < -0.06f) x[i] = 1.06f;
                    else if (x[i] > 1.06f) x[i] = -0.06f;
                }

                int baseColor = colorForParticle(paletteIndex[i]);
                if (mode == SeasonMode.HALLOWEEN) {
                    if (shapeVariant[i] == 0) baseColor = Color.rgb(255, 115, 20);
                    else if (shapeVariant[i] == 1) baseColor = (i % 4 == 0)
                        ? Color.rgb(35, 25, 48) : Color.rgb(138, 63, 235);
                    else baseColor = Color.rgb(248, 246, 255);
                }
                int a = Math.max(18, Math.min(255, Math.round(alpha[i] * dimFactor)));
                if (mode == SeasonMode.HALLOWEEN && shapeVariant[i] == 2) a = Math.min(a, 145);
                if (mode == SeasonMode.EASTER) a = Math.round(255f * dimFactor);
                if (mode == SeasonMode.BIRTHDAY) a = Math.round(a * 0.82f);
                paint.setColor(Color.argb(a, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)));

                float px = x[i] * w;
                float py = y[i] * h;
                float r = effectiveRadiusPx(i);
                drawParticleShape(canvas, i, px, py, r, timeSec);
            }
            if (mode == SeasonMode.EASTER && landingPileEnabled) {
                updateAndDrawEasterBunny(canvas, w, h, dt, dimFactor);
            }
        }

        long elapsed = SystemClock.uptimeMillis() - now;
        long delay = Math.max(0L, FRAME_MIN_MS - elapsed);
        if (delay == 0L) postInvalidateOnAnimation();
        else postInvalidateDelayed(delay);
    }

    private void drawFireworks(Canvas canvas, int w, int h, float dt, float dimFactor) {
        fireworkTimerSec += dt;
        int[] pal = FIREWORK_PALETTES[currentPaletteIdx % FIREWORK_PALETTES.length];
        int leadColor = pal[0];

        if (fireworkPhase == 0) {
            float progress = Math.min(1f, fireworkTimerSec / 0.55f);
            rocketX = rocketX + (rocketTargetX - rocketX) * Math.min(1f, dt * 8f);
            rocketY = 1.04f - (1.04f - rocketTargetY) * (1f - (1f - progress) * (1f - progress));

            for (int t = 5; t >= 0; t--) {
                float trailFrac = t * 0.032f;
                float ty = Math.min(1.06f, rocketY + trailFrac);
                float tx = rocketX + (float) Math.sin((progress - t * 0.08f) * 12f) * 0.008f;
                int trailAlpha = Math.max(30, Math.min(255, Math.round((245f - t * 38f) * dimFactor)));
                paint.setColor(Color.argb(trailAlpha, Color.red(leadColor), Color.green(leadColor), Color.blue(leadColor)));
                float rad = Math.max(2.5f, (4.8f - t * 0.55f) * sizeScale * density);
                canvas.drawCircle(tx * w, ty * h, rad, paint);
            }

            if (progress >= 1f) {
                rocketX = rocketTargetX;
                rocketY = rocketTargetY;
                fireworkPhase = 1;
                fireworkTimerSec = 0f;
            }
        } else if (fireworkPhase == 1) {
            int pulseAlpha = Math.max(60, Math.min(255, Math.round(255f * dimFactor)));
            paint.setColor(Color.argb(pulseAlpha, 255, 255, 255));
            canvas.drawCircle(rocketX * w, rocketY * h, 5.2f * sizeScale * density, paint);
            if (fireworkTimerSec >= 0.14f) {
                fireworkPhase = 2;
                fireworkTimerSec = 0f;
                triggerBurstSparks();
            }
        } else if (fireworkPhase == 2) {
            boolean anyAlive = false;
            for (int i = 0; i < BURST_SPARK_COUNT; i++) {
                ageSec[i] += dt;
                if (ageSec[i] < sparkDelaySec[i]) {
                    anyAlive = true;
                    continue;
                }
                float activeAge = ageSec[i] - sparkDelaySec[i];
                if (activeAge >= lifeSec[i]) continue;
                anyAlive = true;

                vyDpPerSec[i] *= (1f - 0.48f * dt);
                vyDpPerSec[i] += 42f * dt;
                vxDpPerSec[i] *= (1f - 0.48f * dt);
                x[i] += (vxDpPerSec[i] * density * dt) / w;
                y[i] += (vyDpPerSec[i] * density * dt) / h;

                float lifeRatio = activeAge / Math.max(0.25f, lifeSec[i]);
                float fade = (lifeRatio < 0.45f)
                    ? 1.0f
                    : Math.max(0f, 1.0f - ((lifeRatio - 0.45f) / 0.55f));
                int sparkColor = pal[paletteIndex[i] % pal.length];
                int a = Math.max(0, Math.min(255, Math.round(255f * dimFactor * fade)));
                paint.setColor(Color.argb(a, Color.red(sparkColor), Color.green(sparkColor), Color.blue(sparkColor)));

                float r = (2.8f + (i % 3) * 0.9f) * sizeScale * density;
                canvas.drawCircle(x[i] * w, y[i] * h, r, paint);
            }

            if (!anyAlive || fireworkTimerSec >= 2.8f) {
                fireworkPhase = 3;
                fireworkTimerSec = 0f;
                nextFireworkDelaySec = (rng.nextFloat() < 0.32f)
                    ? 0.18f + rng.nextFloat() * 0.38f
                    : 0.75f + rng.nextFloat() * 2.0f;
            }
        } else {
            if (fireworkTimerSec >= nextFireworkDelaySec) {
                startNewFireworkCycle(false);
            }
        }
    }

    private void drawTopBalloonGather(Canvas canvas, int w, int h, float timeSec, float dimFactor) {
        int bAlpha = Math.max(40, Math.min(245, Math.round(225f * dimFactor)));
        for (int k = 0; k < TOP_BALLOON_COUNT; k++) {
            float bob = (float) Math.sin(timeSec * 1.8f + k) * 0.008f;
            float px = topBalloonX[k] * w;
            float py = (topBalloonYOffset[k] + bob) * h;
            float r = topBalloonSizeDp[k] * sizeScale * balloonSizeScale * density;
            int col = topBalloonColor[k];
            paint.setColor(Color.argb(bAlpha, Color.red(col), Color.green(col), Color.blue(col)));
            drawBalloon(canvas, px, py, r);
        }
    }

    private void drawLandingStrip(Canvas canvas, int w, int h, float dimFactor) {
        int stripAlpha = Math.max(25, Math.min(210, Math.round(135 * dimFactor)));
        for (int j = 0; j < LANDING_COUNT; j++) {
            int baseColor = colorForParticle(landPalette[j]);
            paint.setColor(Color.argb(stripAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)));
            float px = landX[j] * w;
            float r = landSizeDp[j] * sizeScale * density * 0.85f;
            float py = h - r * 0.65f - ((j % 3) * r * 0.45f);
            if (mode == SeasonMode.SNOW) {
                canvas.drawCircle(px, py, r, paint);
            } else {
                ovalBounds.set(px - r * 1.3f, py - r * 0.7f, px + r * 1.3f, py + r * 0.7f);
                canvas.drawOval(ovalBounds, paint);
            }
        }
    }

    private float effectiveRadiusPx(int i) {
        float r = baseSizeDp[i] * sizeScale * density;
        if (mode == SeasonMode.HALLOWEEN) {
            return r * (shapeVariant[i] == 0 ? 4.0f : 2.8f);
        }
        if (mode == SeasonMode.EASTER) return r * 3.0f;
        if (mode == SeasonMode.LEAVES) return r * 1.35f;
        if (mode == SeasonMode.BIRTHDAY && i % 4 == 0) return r * 6.2f * balloonSizeScale;
        return r;
    }

    private void drawParticleShape(Canvas canvas, int idx, float px, float py, float r, float timeSec) {
        switch (mode) {
            case SNOW:
                canvas.drawCircle(px, py, r, paint);
                break;
            case LEAVES:
                ovalBounds.set(px - r * 1.5f, py - r * 0.8f,
                            px + r * 1.5f, py + r * 0.8f);
                canvas.save();
                canvas.rotate((float) Math.sin(timeSec * 1.1f + phase[idx]) * 24f, px, py);
                canvas.drawOval(ovalBounds, paint);

                // Central leaf vein and smaller side veins
                int leafColor = paint.getColor();
                accentPaint.setColor(Color.argb(
                    Color.alpha(leafColor),
                    Math.max(0, Color.red(leafColor) - 65),
                    Math.max(0, Color.green(leafColor) - 45),
                    Math.max(0, Color.blue(leafColor) - 35)
                ));
                accentPaint.setStrokeWidth(Math.max(1f, r * 0.07f));
                accentPaint.setStyle(Paint.Style.STROKE);

                canvas.drawLine(px - r * 1.15f, py, px + r * 1.15f, py, accentPaint);
                canvas.drawLine(px - r * 0.25f, py, px - r * 0.65f, py - r * 0.42f, accentPaint);
                canvas.drawLine(px + r * 0.2f, py, px + r * 0.65f, py - r * 0.42f, accentPaint);
                canvas.drawLine(px - r * 0.25f, py, px - r * 0.65f, py + r * 0.42f, accentPaint);
                canvas.drawLine(px + r * 0.2f, py, px + r * 0.65f, py + r * 0.42f, accentPaint);

                accentPaint.setStyle(Paint.Style.FILL);
                canvas.restore();
                break;
            case HALLOWEEN:
                drawHalloweenShape(canvas, idx, px, py, r, timeSec);
                break;
            case EASTER:
                drawEasterEgg(canvas, idx, px, py, r, timeSec);
                break;
            case BIRTHDAY:
                if (idx % 4 == 0) {
                    drawBalloon(canvas, px, py, r);
                } else {
                    ovalBounds.set(px - r * 1.25f, py - r * 0.55f, px + r * 1.25f, py + r * 0.55f);
                    canvas.save();
                    canvas.rotate((timeSec * 140f + phase[idx] * 57f) % 360f, px, py);
                    canvas.drawRect(ovalBounds, paint);
                    canvas.restore();
                }
                break;
            default:
                break;
        }
    }

    private void drawHalloweenShape(Canvas canvas, int idx, float px, float py, float r, float timeSec) {
        int variant = shapeVariant[idx];
        if (variant == 0) {
            int prev = paint.getColor();

            ovalBounds.set(px - r * 1.15f, py - r * 0.9f,
                        px + r * 1.15f, py + r * 0.9f);
            canvas.drawOval(ovalBounds, paint);

            // Pumpkin ribs
            paint.setColor(Color.argb(Color.alpha(prev), 205, 75, 12));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.5f, r * 0.10f));
            canvas.drawOval(px - r * 0.65f, py - r * 0.82f,
                            px + r * 0.05f, py + r * 0.82f, paint);
            canvas.drawOval(px - r * 0.05f, py - r * 0.82f,
                            px + r * 0.65f, py + r * 0.82f, paint);
            paint.setStyle(Paint.Style.FILL);

            // Stem
            paint.setColor(Color.argb(Color.alpha(prev), 76, 153, 54));
            canvas.drawRect(px - r * 0.16f, py - r * 1.25f,
                            px + r * 0.16f, py - r * 0.8f, paint);

            // Eyes and jagged smile
            paint.setColor(Color.argb(Color.alpha(prev), 65, 30, 12));
            shapePath.reset();
            shapePath.moveTo(px - r * 0.65f, py - r * 0.2f);
            shapePath.lineTo(px - r * 0.35f, py - r * 0.48f);
            shapePath.lineTo(px - r * 0.12f, py - r * 0.2f);
            shapePath.close();
            canvas.drawPath(shapePath, paint);

            shapePath.reset();
            shapePath.moveTo(px + r * 0.12f, py - r * 0.2f);
            shapePath.lineTo(px + r * 0.35f, py - r * 0.48f);
            shapePath.lineTo(px + r * 0.65f, py - r * 0.2f);
            shapePath.close();
            canvas.drawPath(shapePath, paint);

            canvas.drawRect(px - r * 0.48f, py + r * 0.18f,
                            px + r * 0.48f, py + r * 0.35f, paint);

            paint.setColor(prev);
        } else if (variant == 1) {
            shapePath.reset();
            float flap = (float) Math.sin(timeSec * 8f + phase[idx]) * r * 0.35f;
            shapePath.moveTo(px, py - r * 0.35f);
            shapePath.lineTo(px + r * 0.65f, py - r * 0.9f + flap);
            shapePath.lineTo(px + r * 1.45f, py - r * 0.2f + flap);
            shapePath.lineTo(px + r * 0.85f, py + r * 0.25f);
            shapePath.lineTo(px + r * 0.45f, py + r * 0.1f);
            shapePath.lineTo(px, py + r * 0.55f);
            shapePath.lineTo(px - r * 0.45f, py + r * 0.1f);
            shapePath.lineTo(px - r * 0.85f, py + r * 0.25f);
            shapePath.lineTo(px - r * 1.45f, py - r * 0.2f + flap);
            shapePath.lineTo(px - r * 0.65f, py - r * 0.9f + flap);
            shapePath.close();
            canvas.drawPath(shapePath, paint);
            
        } else {
            shapePath.reset();
            shapePath.addArc(px - r * 0.9f, py - r * 1.1f, px + r * 0.9f, py + r * 0.7f, 180f, 180f);
            shapePath.lineTo(px + r * 0.9f, py + r * 0.95f);
            shapePath.lineTo(px + r * 0.45f, py + r * 0.65f);
            shapePath.lineTo(px, py + r * 0.95f);
            shapePath.lineTo(px - r * 0.45f, py + r * 0.65f);
            shapePath.lineTo(px - r * 0.9f, py + r * 0.95f);
            shapePath.close();
            canvas.drawPath(shapePath, paint);
        }
    }

    private void drawEasterEgg(Canvas canvas, int idx, float px, float py, float r, float timeSec) {
        canvas.save();
        float eggAngle = easterSettled[idx] ? easterTiltDeg[idx] : (float) Math.sin(timeSec * 1.8f + phase[idx]) * 12f;
        canvas.rotate(eggAngle, px, py);
        ovalBounds.set(px - r * 0.85f, py - r * 1.15f, px + r * 0.85f, py + r * 1.15f);
        canvas.drawOval(ovalBounds, paint);

        int prev = paint.getColor();
        accentPaint.setColor(Color.argb(235, 255, 255, 255));
        canvas.drawLine(px - r * 0.72f, py - r * 0.42f, px + r * 0.72f, py - r * 0.42f, accentPaint);
        canvas.drawLine(px - r * 0.78f, py + r * 0.18f, px + r * 0.78f, py + r * 0.18f, accentPaint);
        canvas.drawCircle(px - r * 0.28f, py - r * 0.72f, Math.max(1.5f, r * 0.10f), accentPaint);
        canvas.drawCircle(px + r * 0.28f, py + r * 0.52f, Math.max(1.5f, r * 0.10f), accentPaint);
        paint.setColor(prev);
        canvas.restore();
    }

    private void updateAndDrawEasterBunny(Canvas canvas, int w, int h, float dt, float dimFactor) {
        bunnyPauseSec -= dt;
        if (!bunnyActive && bunnyPauseSec <= 0f) {
            bunnyActive = true;
            bunnyX = -0.16f;
            bunnyDirection = 1f;
        }
        if (bunnyActive) {
            bunnyX += bunnyDirection * 0.16f * dt;
            float bunnyY = h - 17f * density;
            for (int i = 0; i < PARTICLE_COUNT; i += 2) {
                if (!bunnyCarrying && easterSettled[i] && !easterCollected[i] && easterRollSec[i] <= 0f
                        && Math.abs(x[i] - bunnyX) < 0.055f) {
                    easterCollected[i] = true;
                    bunnyCarrying = true;
                    break;
                }
            }
            if (bunnyX > 1.18f) {
                bunnyActive = false;
                bunnyCarrying = false;
                bunnyPauseSec = 12f + rng.nextFloat() * 10f;
            }
            drawEasterBunny(canvas, bunnyX * w, bunnyY, dimFactor);
        }
    }

    private void drawEasterBunny(Canvas canvas, float cx, float cy, float dimFactor) {
        int a = Math.max(80, Math.min(255, Math.round(245f * dimFactor)));
        paint.setColor(Color.argb(a, 248, 246, 240));
        float unit = density * sizeScale;
        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(bunnyDirection, 1f);
        canvas.drawOval(-12f * unit, -16f * unit, 12f * unit, 7f * unit, paint);
        canvas.drawCircle(10f * unit, -17f * unit, 8f * unit, paint);
        canvas.drawOval(5f * unit, -39f * unit, 11f * unit, -19f * unit, paint);
        canvas.drawOval(13f * unit, -38f * unit, 19f * unit, -19f * unit, paint);
        paint.setColor(Color.argb(a, 238, 155, 175));
        canvas.drawOval(7f * unit, -36f * unit, 9f * unit, -22f * unit, paint);
        canvas.drawOval(15f * unit, -35f * unit, 17f * unit, -22f * unit, paint);
        paint.setColor(Color.argb(a, 55, 48, 55));
        canvas.drawCircle(13f * unit, -19f * unit, 1.2f * unit, paint);
        if (bunnyCarrying) {
            paint.setColor(Color.argb(a, 248, 186, 218));
            ovalBounds.set(-13f * unit, -28f * unit, -3f * unit, -14f * unit);
            canvas.drawOval(ovalBounds, paint);
        }
        canvas.restore();
    }

    private void drawBalloon(Canvas canvas, float px, float py, float r) {
        ovalBounds.set(px - r * 0.85f, py - r * 1.1f, px + r * 0.85f, py + r * 0.9f);
        canvas.drawOval(ovalBounds, paint);
        canvas.drawCircle(px, py + r * 0.98f, Math.max(2.5f, r * 0.16f), paint);
        int prev = paint.getColor();
        int shineAlpha = Math.max(55, Math.min(190, Color.alpha(prev)));
        accentPaint.setColor(Color.argb(shineAlpha, 255, 255, 255));
        ovalBounds.set(px - r * 0.48f, py - r * 0.78f, px - r * 0.12f, py - r * 0.18f);
        canvas.drawOval(ovalBounds, accentPaint);
        accentPaint.setColor(Color.argb(Math.max(65, Color.alpha(prev) / 2), 240, 240, 240));
        canvas.drawLine(px, py + r * 1.1f, px + (float)Math.sin(py * 0.01f) * r * 0.12f, py + r * 2.1f, accentPaint);
        paint.setColor(prev);
    }

    private int colorForParticle(int slot) {
        if (nightMode && mode == SeasonMode.SNOW) return nightTint;
        switch (mode) {
            case LEAVES:
                if (slot == 0) return Color.rgb(217, 119, 36);
                if (slot == 1) return Color.rgb(186, 67, 36);
                return Color.rgb(235, 174, 52);
            case HALLOWEEN:
                if (slot == 0) return Color.rgb(255, 115, 20);
                if (slot == 1) return Color.rgb(138, 63, 235);
                return Color.rgb(245, 240, 255);
            case EASTER:
                if (slot == 0) return Color.rgb(248, 186, 218);
                if (slot == 1) return Color.rgb(174, 230, 200);
                if (slot == 2) return Color.rgb(188, 216, 255);
                return Color.rgb(255, 238, 165);
            case BIRTHDAY:
                if (slot == 0) return Color.rgb(255, 82, 132);
                if (slot == 1) return Color.rgb(52, 188, 255);
                if (slot == 2) return Color.rgb(255, 202, 40);
                return Color.rgb(122, 222, 92);
            case SNOW:
            default:
                return Color.WHITE;
        }
    }
}
