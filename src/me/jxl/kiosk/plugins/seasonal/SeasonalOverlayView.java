package me.jxl.kiosk.plugins.seasonal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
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

    private static final int PARTICLE_COUNT = 2000;
    private static final int LANDING_COUNT = 36;
    private static int BURST_SPARK_COUNT = 120;
    private static final long FRAME_MIN_MS = 33L;
    private static final float LEAF_DEPARTURE_DURATION = 2.5f;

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
    private final float[] sparkDepth = new float[PARTICLE_COUNT];
    private final float[] sparkDepthVelocity = new float[PARTICLE_COUNT];
    private final float[] ageSec = new float[PARTICLE_COUNT];
    private final float[] lifeSec = new float[PARTICLE_COUNT];
    private final float[] sparkDelaySec = new float[PARTICLE_COUNT];
    private final float[] baseSizeDp = new float[PARTICLE_COUNT];
    private final float[] phase = new float[PARTICLE_COUNT];
    private final int[] alpha = new int[PARTICLE_COUNT];
    private final int[] paletteIndex = new int[PARTICLE_COUNT];
    private final int[] shapeVariant = new int[PARTICLE_COUNT];

    // One secondary glitter fragment per main spark at most.
    private final boolean[] fragmentSpawned = new boolean[PARTICLE_COUNT];
    private final float[] fragmentX = new float[PARTICLE_COUNT];
    private final float[] fragmentY = new float[PARTICLE_COUNT];
    private final float[] fragmentVx = new float[PARTICLE_COUNT];
    private final float[] fragmentVy = new float[PARTICLE_COUNT];
    private final float[] fragmentAge = new float[PARTICLE_COUNT];
    private final float[] fragmentLife = new float[PARTICLE_COUNT];
    private final int[] fragmentPalette = new int[PARTICLE_COUNT];

    private final float[] landX = new float[LANDING_COUNT];
    private final float[] landSizeDp = new float[LANDING_COUNT];
    private final int[] landPalette = new int[LANDING_COUNT];

    private final boolean[] settled = new boolean[PARTICLE_COUNT];
    private final boolean[] leafDeparting = new boolean[PARTICLE_COUNT];
    private final boolean[] leafInitialScatter = new boolean[PARTICLE_COUNT];
    private final boolean[] balloonPopping = new boolean[PARTICLE_COUNT];
    private final boolean[] balloonWaitForTop = new boolean[PARTICLE_COUNT];
    private final float[] balloonPopAgeSec = new float[PARTICLE_COUNT];
    // Marks the first vertically distributed wave so its landing times are
    // phase-staggered across the configured lifetime instead of synchronising.
    private final int[] supportIndex = new int[PARTICLE_COUNT];
    private final float[] settledBobPhase = new float[PARTICLE_COUNT];
    private final float[] particleSpawnDelaySec = new float[PARTICLE_COUNT];
    private final float[] settledLeafAngleDeg = new float[PARTICLE_COUNT];

    private float density = 1f;
    private long lastDrawMs = 0L;
    private SeasonMode mode = SeasonMode.SNOW;
    private float sizeScale = 1.0f;
    private boolean landingPileEnabled = false;
    private boolean leavesInitialising = false;
    private int activeParticleCount = 140;
    private int halloweenPumpkinCount = 56, halloweenBatCount = 42, halloweenGhostCount = 42;
    private int birthdayBalloonCount = 35, birthdayConfettiCount = 105;
    private float pumpkinSizeScale = 1f, batSizeScale = 1f, ghostSizeScale = 1f;
    private float balloonTypeSizeScale = 1f, confettiSizeScale = 1f;
    private float fallSpeedScale = 1f, driftSpeedScale = 1f, spawnIntervalScale = 1f, lifetimeScale = 1f;
    private float pileAttraction = 1f;
    private int snowStylePreset = 1;
    private boolean leafBoundaryInteraction = true;
    private float leavesFallScale = 1f, leavesWindScale = 1f;
    private boolean balloonTopGatherEnabled = false;
    private float balloonPopAfterSec = 18f;
    private boolean nightMode = false;
    private int nightTint = Color.WHITE;

    private static final int FIREWORK_SLOT_COUNT = 2;
    private static final int FIREWORK_SLOT_CAPACITY = PARTICLE_COUNT / FIREWORK_SLOT_COUNT;
    private final int[] fireworkPhase = new int[] {0, 3};
    private final float[] fireworkTimerSec = new float[FIREWORK_SLOT_COUNT];
    private final float[] rocketX = new float[] {0.5f, 0.5f};
    private final float[] rocketY = new float[] {1.04f, 1.04f};
    private final float[] rocketTargetX = new float[] {0.5f, 0.5f};
    private final float[] rocketTargetY = new float[] {0.30f, 0.30f};
    private final int[] currentPaletteIdx = new int[FIREWORK_SLOT_COUNT];
    private final float[] nextFireworkDelaySec = new float[] {1.65f, 1.35f};
    private int fireworksQuality = 0;
    private final boolean[] easterSettled = new boolean[PARTICLE_COUNT];
    private final boolean[] easterFading = new boolean[PARTICLE_COUNT];
    private final float[] easterFadeSec = new float[PARTICLE_COUNT];
    private final float[] easterRestSec = new float[PARTICLE_COUNT];
    private final float[] easterSpawnDelaySec = new float[PARTICLE_COUNT];
    private final float[] easterTiltDeg = new float[PARTICLE_COUNT];
    private final float[] easterRollSec = new float[PARTICLE_COUNT];
    private final float[] easterRollStartX = new float[PARTICLE_COUNT];
    private final float[] easterAngularVelocity = new float[PARTICLE_COUNT];
    private final float[] easterSpinFriction = new float[PARTICLE_COUNT];
    private final boolean[] easterGroundContact = new boolean[PARTICLE_COUNT];
    private final float[] easterTargetTilt = new float[PARTICLE_COUNT];
    private final float[] easterRollDirection = new float[PARTICLE_COUNT];
    private final int[] easterBounceCount = new int[PARTICLE_COUNT];
    private int easterQualityPreset = 0;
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

    }

    private int fireworkSparkCount() {
        return Math.max(5, Math.min(FIREWORK_SLOT_CAPACITY, BURST_SPARK_COUNT / FIREWORK_SLOT_COUNT));
    }

    private void startNewFireworkCycle(int slot, boolean initialReady) {
        currentPaletteIdx[slot] = (currentPaletteIdx[slot] + 1 + rng.nextInt(FIREWORK_PALETTES.length - 1)) % FIREWORK_PALETTES.length;
        rocketTargetX[slot] = slot == 0 ? 0.08f + rng.nextFloat() * 0.84f : 0.12f + rng.nextFloat() * 0.76f;
        rocketTargetY[slot] = 0.12f + rng.nextFloat() * 0.34f;
        // Every rocket launches from a shared point near the bottom centre.
        rocketX[slot] = 0.5f;
        rocketY[slot] = 1.05f;
        fireworkTimerSec[slot] = 0f;
        fireworkPhase[slot] = initialReady ? 2 : 0;
        if (fireworkPhase[slot] == 2) {
            rocketX[slot] = rocketTargetX[slot];
            rocketY[slot] = rocketTargetY[slot];
            triggerBurstSparks(slot);
        }
    }

    private void triggerBurstSparks(int slot) {
        int start = slot * FIREWORK_SLOT_CAPACITY;
        int end = start + FIREWORK_SLOT_CAPACITY;
        int count = fireworkSparkCount();
        for (int i = start; i < end; i++) {
            fragmentSpawned[i] = false;
            fragmentAge[i] = 99f;
            if (i < start + count) {
                double angle = rng.nextDouble() * Math.PI * 2.0;
                float roll = rng.nextFloat();
                // Keep a deliberate inner cloud so dense bursts do not become hollow rings.
                boolean innerSpark = roll < 0.22f;
                float speed = innerSpark ? 6f + rng.nextFloat() * 29f
                    : (roll < 0.43f ? 35f + rng.nextFloat() * 55f
                    : (roll < 0.70f ? 95f + rng.nextFloat() * 85f : 185f + rng.nextFloat() * 205f));
                speed *= fallSpeedScale;
                x[i] = rocketX[slot]; y[i] = rocketY[slot];
                vxDpPerSec[i] = (float) Math.cos(angle) * speed;
                vyDpPerSec[i] = (float) Math.sin(angle) * speed - (innerSpark ? 3f : 20f) * fallSpeedScale;
                sparkDepth[i] = (rng.nextFloat() - 0.5f) * (innerSpark ? 1.6f : 1.1f);
                sparkDepthVelocity[i] = (rng.nextFloat() - 0.5f) * (innerSpark ? 1.7f : 1.2f);
                sparkDelaySec[i] = rng.nextFloat() * 0.12f;
                ageSec[i] = 0f;
                lifeSec[i] = (innerSpark ? 2.35f + rng.nextFloat() * 0.9f
                    : 1.85f + rng.nextFloat() * 0.85f) * lifetimeScale;
                paletteIndex[i] = i % 4;
            } else {
                ageSec[i] = 99f;
                lifeSec[i] = 1f;
            }
        }
    }

    private void resetParticle(int i, boolean initialScatter) {
        easterSettled[i] = false;
        easterFading[i] = false;
        easterFadeSec[i] = 0f;
        settled[i] = false;
        leafDeparting[i] = false;
        leafInitialScatter[i] = mode == SeasonMode.LEAVES && initialScatter;
        balloonPopping[i] = false;
        balloonWaitForTop[i] = false;
        balloonPopAgeSec[i] = 0f;
        supportIndex[i] = -2;
        settledBobPhase[i] = rng.nextFloat() * (float) (Math.PI * 2);
        particleSpawnDelaySec[i] = 0f;
        easterRestSec[i] = 0f;
        easterSpawnDelaySec[i] = 0f;
        easterTiltDeg[i] = 0f;
        easterRollSec[i] = 0f;
        easterGroundContact[i] = false;
        easterRollStartX[i] = 0f;
        // Preserve a little independent spin at spawn; surface contact, not
        // arbitrary airborne damping, is what should bring it to rest.
        easterAngularVelocity[i] = (rng.nextFloat() - 0.5f) * 85f;
        easterSpinFriction[i] = 1.8f + rng.nextFloat() * 1.8f;
        easterTargetTilt[i] = 90f;
        easterRollDirection[i] = rng.nextBoolean() ? 1f : -1f;
        easterBounceCount[i] = 0;
        if (mode == SeasonMode.LEAVES) { shapeVariant[i] = rng.nextInt(5); settledLeafAngleDeg[i] = 0f; }
        if (mode == SeasonMode.FIREWORKS) {
            ageSec[i] = 99f;
            lifeSec[i] = 1f;
            return;
        }

        if (mode == SeasonMode.EASTER) {
            paletteIndex[i] = rng.nextInt(8);
            shapeVariant[i] = rng.nextInt(4);
            x[i] = 0.06f + rng.nextFloat() * 0.88f;
            y[i] = -0.12f;
            ageSec[i] = 0f;
            lifeSec[i] = 30f * lifetimeScale;
            vxDpPerSec[i] = (rng.nextFloat() - 0.5f) * 16f;
            vyDpPerSec[i] = 12f + rng.nextFloat() * 12f;
            easterSpawnDelaySec[i] = (initialScatter
               ? (i % 2 == 0 ? rng.nextFloat() * 5f : 2.5f + rng.nextFloat() * 5f)
               : 3f + rng.nextFloat() * 4f) * spawnIntervalScale;
            return;
        }

        if (mode == SeasonMode.BIRTHDAY && i < birthdayBalloonCount) {
            paletteIndex[i] = i % 7;
            x[i] = rng.nextFloat();
            if (initialScatter) {
                // Start every balloon below the viewport, distributed across
                // two full screen-heights so they drift into view gradually.
                int balloonCount = Math.max(1, birthdayBalloonCount);
                y[i] = 1.02f + ((i % balloonCount + rng.nextFloat()) / balloonCount) * 2.0f;
            } else {
                y[i] = 1.12f;
            }
            particleSpawnDelaySec[i] = initialScatter ? 0f : (0.8f + rng.nextFloat() * 3.8f) * spawnIntervalScale;
            ageSec[i] = 0f;
            balloonWaitForTop[i] = initialScatter;
            lifeSec[i] = balloonPopAfterSec <= 0f ? Float.MAX_VALUE : Math.max(5f, balloonPopAfterSec * (0.65f + rng.nextFloat() * 1.10f)) * lifetimeScale;
            vxDpPerSec[i] = (rng.nextBoolean() ? 1f : -1f) * (8f + rng.nextFloat() * 10f) * driftSpeedScale;
            vyDpPerSec[i] = -(22f + rng.nextFloat() * 18f) * fallSpeedScale;
            return;
        }

        x[i] = rng.nextFloat();
        if ((mode == SeasonMode.LEAVES || mode == SeasonMode.SNOW) && initialScatter) {
            // Stratify the initial field vertically so the first wave is evenly
            // distributed instead of clustering inside the visible screen.
            int spreadCount = Math.max(1, activeParticleCount);
            if (mode == SeasonMode.LEAVES) {
                // Leaves span 150% of the screen, from half a screen above to the bottom.
                y[i] = -0.5f + ((i % spreadCount + rng.nextFloat()) / spreadCount) * 1.5f;
            } else {
                // Snow spans 200% of the screen: half starts above the viewport
                // and falls into view while the other half is already on-screen.
                y[i] = -1.0f + ((i % spreadCount + rng.nextFloat()) / spreadCount) * 2.0f;
            }
        } else {
            y[i] = initialScatter ? rng.nextFloat() : -0.06f;
        }
        ageSec[i] = 0f;
        float baseFall = (20f + rng.nextFloat() * 28f) * fallSpeedScale;
        float minimumFallSpeed = mode == SeasonMode.LEAVES ? baseFall * 0.75f : (mode == SeasonMode.HALLOWEEN ? baseFall * 1.15f : baseFall);
        float screenHeightDp = Math.max(800f, getHeight() / Math.max(1f, density));
        float fallTimeFloor = Math.max(8f, screenHeightDp / Math.max(8f, minimumFallSpeed) * 1.25f);
        lifeSec[i] = Math.max(fallTimeFloor, (mode == SeasonMode.HALLOWEEN ? 12f + rng.nextFloat() * 6f : 8f) * lifetimeScale);
        float baseDrift = (10f + rng.nextFloat() * 16f) * driftSpeedScale;
        if (mode == SeasonMode.SNOW) {
            if (snowStylePreset == 0) { baseFall *= 0.82f; baseDrift *= 0.55f; }
            else if (snowStylePreset == 1) { baseFall *= 0.95f; baseDrift *= 1.45f; }
            else if (snowStylePreset == 2) { baseFall *= 0.68f; baseDrift *= 0.72f; }
            else { baseFall *= 1.35f; baseDrift *= 1.8f; }
        } else if (mode == SeasonMode.LEAVES) {
            baseFall *= 0.82f * leavesFallScale;
            baseDrift *= 1.15f * leavesWindScale;
        } else if (mode == SeasonMode.HALLOWEEN) {
            baseFall *= 1.15f;
            baseDrift *= 1.35f;
        } else if (mode == SeasonMode.EASTER) {
            baseFall *= 0.45f;
            baseDrift *= 0.65f;
        }
        vxDpPerSec[i] = (rng.nextBoolean() ? 1f : -1f) * baseDrift;
        vyDpPerSec[i] = baseFall;
        if (mode == SeasonMode.LEAVES) {
            // The initial leaf field is already vertically distributed, so do not
            // hide particles behind startup timers. Keep staggered delays on respawn.
            particleSpawnDelaySec[i] = initialScatter ? 0f : rng.nextFloat() * 2f * spawnIntervalScale;
        } else if (mode == SeasonMode.SNOW) {
            // Show the full stratified initial wave immediately. Keep respawns
            // staggered so flakes re-enter gradually from above the screen.
            particleSpawnDelaySec[i] = initialScatter ? 0f : rng.nextFloat() * 2f * spawnIntervalScale;
        } else if (mode == SeasonMode.BIRTHDAY && i >= birthdayBalloonCount) {
            particleSpawnDelaySec[i] = (initialScatter ? rng.nextFloat() * 5f : rng.nextFloat() * 2f) * spawnIntervalScale;
        }
        if (mode == SeasonMode.HALLOWEEN) {
            int total = Math.max(1, halloweenPumpkinCount + halloweenBatCount + halloweenGhostCount);
            int slot = i % total;
            shapeVariant[i] = slot < halloweenPumpkinCount ? 0 : (slot < halloweenPumpkinCount + halloweenBatCount ? 1 : 2);
            particleSpawnDelaySec[i] = (initialScatter ? rng.nextFloat() * (shapeVariant[i] == 0 ? 9f : 14f)
                : (shapeVariant[i] == 0 ? 2.5f + rng.nextFloat() * 4f : (shapeVariant[i] == 1 ? 2f + rng.nextFloat() * 4f : 5f + rng.nextFloat() * 7f))) * spawnIntervalScale;
        }
        if (mode == SeasonMode.HALLOWEEN && shapeVariant[i] == 1) {
            vxDpPerSec[i] = (rng.nextBoolean() ? 1f : -1f) * (18f + rng.nextFloat() * 26f) * driftSpeedScale;
            vyDpPerSec[i] = (rng.nextBoolean() ? 1f : -1f) * (10f + rng.nextFloat() * 22f) * fallSpeedScale;
        } else if (mode == SeasonMode.HALLOWEEN && shapeVariant[i] == 2) {
            vyDpPerSec[i] = 0f;
            vxDpPerSec[i] = (rng.nextBoolean() ? 1f : -1f) * (7f + rng.nextFloat() * 10f) * driftSpeedScale;
        }
    }

    void setSeasonMode(SeasonMode nextMode) {
        if (nextMode == null) nextMode = SeasonMode.NONE;
        if (this.mode != nextMode) {
            this.mode = nextMode;
            if (nextMode == SeasonMode.FIREWORKS) {
                startNewFireworkCycle(0, false);
                fireworkPhase[1] = 3;
                fireworkTimerSec[1] = 0f;
                nextFireworkDelaySec[1] = 0.8f + rng.nextFloat() * 1.8f;
            }
            for (int i = 0; i < PARTICLE_COUNT; i++) {
                // Distribute Snow and Leaves vertically on their initial wave.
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

    void setParticleCount(int count) {
        int safe = Math.max(0, Math.min(PARTICLE_COUNT, count));
        if (activeParticleCount != safe) {
            activeParticleCount = safe;
            if (mode == SeasonMode.LEAVES || mode == SeasonMode.SNOW) {
                // Rebuild the startup field using the final configured count.
                for (int i = 0; i < activeParticleCount; i++) resetParticle(i, true);
            }
            postInvalidateOnAnimation();
        }
    }

    void setSparkCount(int count) {
        BURST_SPARK_COUNT = Math.max(10, Math.min(PARTICLE_COUNT, count));
        postInvalidateOnAnimation();
    }
    void setFireworksQuality(int quality) {
        fireworksQuality = Math.max(0, Math.min(2, quality));
        postInvalidateOnAnimation();
    }
    void setEasterQualityPreset(int quality) {
        int safe = Math.max(0, Math.min(4, quality));
        if (easterQualityPreset != safe) {
            easterQualityPreset = safe;
            for (int i = 0; i < activeParticleCount; i++) resetParticle(i, true);
        }
        postInvalidateOnAnimation();
    }
    void setHalloweenMix(int pumpkins, int bats, int ghosts) {
        int p = Math.max(0, Math.min(PARTICLE_COUNT, pumpkins));
        int b = Math.max(0, Math.min(PARTICLE_COUNT - p, bats));
        int g = Math.max(0, Math.min(PARTICLE_COUNT - p - b, ghosts));
        if (p != halloweenPumpkinCount || b != halloweenBatCount || g != halloweenGhostCount) {
            halloweenPumpkinCount = p; halloweenBatCount = b; halloweenGhostCount = g;
            for (int i = 0; i < activeParticleCount; i++) resetParticle(i, true);
        }
        postInvalidateOnAnimation();
    }
    void setBirthdayMix(int balloons, int confetti) {
        int b = Math.max(0, Math.min(PARTICLE_COUNT, balloons));
        int c = Math.max(0, Math.min(PARTICLE_COUNT - b, confetti));
        if (b != birthdayBalloonCount || c != birthdayConfettiCount) {
            birthdayBalloonCount = b; birthdayConfettiCount = c;
            for (int i = 0; i < activeParticleCount; i++) resetParticle(i, true);
        }
        postInvalidateOnAnimation();
    }
    void setTypeSizes(float pumpkins, float bats, float ghosts, float balloons, float confetti) {
        pumpkinSizeScale = pumpkins; batSizeScale = bats; ghostSizeScale = ghosts;
        balloonTypeSizeScale = balloons; confettiSizeScale = confetti;
        postInvalidateOnAnimation();
    }
    void setAdvancedMotion(float fall, float drift, float spawn, float life) {
        float nextFall = Math.max(0.25f, Math.min(3f, fall));
        float nextDrift = Math.max(0.25f, Math.min(3f, drift));
        float nextSpawn = Math.max(0.25f, Math.min(3f, spawn));
        float nextLife = Math.max(0.25f, Math.min(3f, life));
        float fallRatio = nextFall / fallSpeedScale;
        float driftRatio = nextDrift / driftSpeedScale;
        float spawnRatio = nextSpawn / spawnIntervalScale;
        float lifeRatio = nextLife / lifetimeScale;
        for (int i = 0; i < activeParticleCount; i++) {
            vxDpPerSec[i] *= (mode == SeasonMode.FIREWORKS ? fallRatio : driftRatio);
            vyDpPerSec[i] *= fallRatio;
            particleSpawnDelaySec[i] *= spawnRatio;
            easterSpawnDelaySec[i] *= spawnRatio;
            if (lifeSec[i] > ageSec[i] && lifeSec[i] < Float.MAX_VALUE) {
                lifeSec[i] = ageSec[i] + (lifeSec[i] - ageSec[i]) * lifeRatio;
            }
        }
        fallSpeedScale = nextFall;
        driftSpeedScale = nextDrift;
        spawnIntervalScale = nextSpawn;
        lifetimeScale = nextLife;
        postInvalidateOnAnimation();
    }
    void setLeavesPhysics() {
        leavesFallScale = 1f;
        leavesWindScale = 1f;
        postInvalidateOnAnimation();
    }

    void setLeafBoundaryInteraction(boolean enabled) {
        if (leafBoundaryInteraction != enabled) {
            leafBoundaryInteraction = enabled;
            if (!enabled && mode == SeasonMode.LEAVES) {
                for (int i = 0; i < activeParticleCount; i++) {
                    if (settled[i]) {
                        settled[i] = false;
                        leafDeparting[i] = false;
                        supportIndex[i] = -2;
                    }
                }
            }
            postInvalidateOnAnimation();
        }
    }

    void setSnowStylePreset(int preset) {
        int next = Math.max(0, Math.min(3, preset));
        if (snowStylePreset != next) {
            snowStylePreset = next;
            for (int i = 0; i < activeParticleCount; i++) resetParticle(i, true);
        }
        postInvalidateOnAnimation();
    }

    void setPileAttraction(float attraction) {
        pileAttraction = Math.max(0.01f, Math.min(0.09f, attraction));
        postInvalidateOnAnimation();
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
            if (!enabled && mode == SeasonMode.BIRTHDAY) {
                // Turning gathering off releases balloons that were resting at the top.
                for (int i = 0; i < Math.min(activeParticleCount, birthdayBalloonCount); i++) {
                    if (settled[i]) {
                        settled[i] = false;
                        vyDpPerSec[i] = -(22f + rng.nextFloat() * 18f);
                        vxDpPerSec[i] = (rng.nextBoolean() ? 1f : -1f) * (8f + rng.nextFloat() * 10f);
                    }
                }
            }
            postInvalidateOnAnimation();
        }
    }

    void setBalloonPopAfterSec(float seconds) {
        balloonPopAfterSec = Math.max(0f, Math.min(120f, seconds));
        postInvalidateOnAnimation();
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

        if (landingPileEnabled && mode == SeasonMode.SNOW) {
            drawLandingStrip(canvas, w, h, dimFactor);
        }


        if (mode == SeasonMode.FIREWORKS) {
            drawFireworks(canvas, w, h, dt, dimFactor);
        } else {
            for (int i = 0; i < activeParticleCount; i++) {
                if (easterSpawnDelaySec[i] > 0f) {
                    easterSpawnDelaySec[i] -= dt;
                    continue;
                }
                if (particleSpawnDelaySec[i] > 0f) {
                    particleSpawnDelaySec[i] -= dt;
                    continue;
                }
                // A supported egg wakes only when its actual support disappears
                // or starts moving. Finishing its own roll animation is not a reason
                // to launch it or inject random horizontal energy.
                if (settled[i] && supportIndex[i] >= 0 && !settled[supportIndex[i]]) {
                    settled[i] = false;
                    easterSettled[i] = false;
                    supportIndex[i] = -2;
                    easterRestSec[i] = 0f;
                    easterRollSec[i] = 0f;
                    vyDpPerSec[i] = 0f;
                }
                if (mode != SeasonMode.BIRTHDAY || i >= birthdayBalloonCount
                        || (!balloonWaitForTop[i] && y[i] <= 1.02f)) ageSec[i] += dt;
                if (mode == SeasonMode.EASTER) {
                    if (settled[i] && ageSec[i] >= lifeSec[i]) {
                        easterFading[i] = true;
                        easterFadeSec[i] += dt;
                        if (easterFadeSec[i] >= 1.8f) { resetParticle(i, false); continue; }
                    }
                    if (!settled[i]) {
                        if (easterGroundContact[i]) {
                            updateEasterGroundRoll(i, w, h, dt);
                        } else {
                            vyDpPerSec[i] += 185f * fallSpeedScale * dt;
                            vxDpPerSec[i] *= (1f - 0.28f * dt);
                            easterTiltDeg[i] += easterAngularVelocity[i] * dt;
                            easterAngularVelocity[i] *= Math.max(0f, 1f - easterSpinFriction[i] * 0.12f * dt);
                            x[i] += (vxDpPerSec[i] * density * dt) / w;
                            y[i] += (vyDpPerSec[i] * density * dt) / h;
                            float impactSpeed = Math.abs(vyDpPerSec[i]);
                            float impactVx = vxDpPerSec[i];
                            boolean landed = landingPileEnabled && settleEasterOnGround(i, w, h);
                            if (landed) {
                                float restitution = easterQualityPreset == 0 ? 0.04f
                                    : (easterQualityPreset == 1 ? 0.025f
                                    : (easterQualityPreset == 2 ? 0.035f
                                    : (easterQualityPreset == 3 ? 0.018f : 0.028f)));
                                float reboundSpeed = impactSpeed * restitution;
                                if (reboundSpeed > (easterQualityPreset == 0 ? 34f : 24f)) {
                                    vyDpPerSec[i] = -reboundSpeed;
                                    vxDpPerSec[i] = impactVx * 0.65f;
                                    easterGroundContact[i] = false;
                                    applyEasterTravelSpin(i);
                                } else {
                                    // Do not freeze a floor landing. Keep the body dynamic
                                    // and let gravity acting about the offset ellipse contact
                                    // point create the roll toward its stable side.
                                    easterGroundContact[i] = true;
                                    easterSettled[i] = false;
                                    settled[i] = false;
                                    supportIndex[i] = -1;
                                    vyDpPerSec[i] = 0f;
                                    vxDpPerSec[i] = impactVx;
                                    lifeSec[i] = ageSec[i] + (9f + rng.nextFloat() * 7f) * lifetimeScale;
                                    updateEasterGroundRoll(i, w, h, dt);
                                }
                            } else if (y[i] > 1.08f) {
                                resetParticle(i, false);
                            }
                        }
                    }
                } else if (mode == SeasonMode.BIRTHDAY && i < birthdayBalloonCount) {
                    if (balloonPopping[i]) {
                        balloonPopAgeSec[i] += dt;
                        if (balloonPopAgeSec[i] >= 0.20f) {
                            resetParticle(i, false);
                            continue;
                        }
                    } else if (balloonPopAfterSec > 0f && y[i] <= 1.02f && ageSec[i] >= lifeSec[i]) {
                        // Fade and slightly expand before respawning rather than vanishing.
                        balloonPopping[i] = true;
                        balloonPopAgeSec[i] = 0f;
                        settled[i] = false;
                    } else if (!settled[i]) {
                        float swayWave = (float) Math.sin(timeSec * 1.4f + phase[i]);
                        x[i] += ((vxDpPerSec[i] * swayWave) * density * dt) / w;
                        y[i] += (vyDpPerSec[i] * density * dt) / h;
                        if (balloonTopGatherEnabled) {
                            // Place the balloon so its upper curve just meets the top edge.
                            float topRestY = (effectiveRadiusPx(i) * 1.08f) / Math.max(1f, h);
                            if (y[i] <= topRestY) {
                                balloonWaitForTop[i] = false;
                                settled[i] = true;
                                y[i] = topRestY;
                                vyDpPerSec[i] = 0f;
                                vxDpPerSec[i] *= 0.12f;
                            }
                        } else if (y[i] <= 0f) {
                            // The initial wave gets its full ascent before its pop timer starts.
                            balloonWaitForTop[i] = false;
                        }
                        if (!balloonTopGatherEnabled && y[i] < -0.18f) {
                            // With gathering disabled, let balloons leave naturally;
                            // popping remains controlled by their configured lifetime.
                            resetParticle(i, false);
                            continue;
                        }
                    } else {
                        x[i] += (float)Math.sin(timeSec * 0.28f + phase[i]) * 0.000035f;
                    }
                    if (x[i] < -0.1f) x[i] = 1.1f;
                    else if (x[i] > 1.1f) x[i] = -0.1f;
                } else if (mode == SeasonMode.HALLOWEEN) {
                    float sway = (float) Math.sin(timeSec * 1.5f + phase[i]);

                    if (settled[i] && ageSec[i] >= lifeSec[i]) { resetParticle(i, false); continue; }
                    if (ageSec[i] >= lifeSec[i] && !settled[i]) { resetParticle(i, false); continue; }
                    if (shapeVariant[i] == 1) {
                        // Bats steer through broad arcs. The wingbeat adds lift on
                        // the power stroke and a softer bob during recovery.
                        float turn = (float)Math.sin(timeSec * 0.58f + phase[i] * 0.63f);
                        float glide = (float)Math.sin(timeSec * 0.91f + phase[i] * 0.47f);
                        float wingPhase = timeSec * 32.0f + phase[i];
                        float wingDrive = (float)Math.sin(wingPhase) + 0.22f * (float)Math.sin(wingPhase * 2f - 0.65f);
                        vxDpPerSec[i] = Math.max(-72f, Math.min(72f, vxDpPerSec[i] + turn * 7.5f * dt));
                        vyDpPerSec[i] = Math.max(-42f, Math.min(42f, vyDpPerSec[i] + (glide * 2.2f - wingDrive * 4.2f) * dt));
                        x[i] += ((vxDpPerSec[i] + turn * 7f) * density * dt) / w;
                        y[i] += ((vyDpPerSec[i] * 0.45f + glide * 4.5f - wingDrive * 2.2f) * density * dt) / h;
                    } else if (shapeVariant[i] == 2) {
                        // Ghosts drift horizontally with a slow vertical bob.
                        x[i] += ((vxDpPerSec[i] + sway * 5f) * density * dt) / w;
                        y[i] += ((float)Math.sin(timeSec * 1.05f + phase[i]) * 7f * density * dt) / h;
                    } else {
                        // Pumpkins fall under gravity, then use the same support system as Easter eggs.
                        if (settled[i]) {
                            if (ageSec[i] >= lifeSec[i]) { resetParticle(i, false); continue; }
                            x[i] += (float)Math.sin(timeSec * 0.35f + phase[i]) * 0.000012f;
                        } else {
                            vyDpPerSec[i] += 24f * fallSpeedScale * dt;
                            x[i] += ((vxDpPerSec[i] * 0.25f + sway * 3f) * density * dt) / w;
                            y[i] += (vyDpPerSec[i] * density * dt) / h;
                            if (landingPileEnabled && settleOnBottomScatter(i, w, h)) {
                                lifeSec[i] = ageSec[i] + (12f + rng.nextFloat() * 8f) * lifetimeScale;
                            } else if (y[i] > 1.06f) resetParticle(i, false);
                        }
                    }
                    if (shapeVariant[i] == 0 && !landingPileEnabled && y[i] > 1.06f) resetParticle(i, false);
                    if (shapeVariant[i] != 0) {
                        if (x[i] < -0.12f) x[i] = 1.12f;
                        else if (x[i] > 1.12f) x[i] = -0.12f;
                        if (y[i] < -0.12f) y[i] = 1.12f;
                        else if (y[i] > 1.12f) y[i] = -0.12f;
                    }
                    if (x[i] < -0.1f) x[i] = 1.1f;
                    else if (x[i] > 1.1f) x[i] = -0.1f;

                } else {
                if (settled[i] && mode == SeasonMode.LEAVES && !leafDeparting[i]
                        && ageSec[i] >= lifeSec[i] - LEAF_DEPARTURE_DURATION) {
                    // Lift the leaf from its resting position shortly before its
                    // post-landing lifetime ends, then let it drift off-screen.
                    settled[i] = false;
                    leafDeparting[i] = true;
                    supportIndex[i] = -2;
                    vyDpPerSec[i] = 42f + rng.nextFloat() * 22f;
                    vxDpPerSec[i] += (rng.nextBoolean() ? 1f : -1f) * (18f + rng.nextFloat() * 28f);
                }
                if (settled[i] && (mode == SeasonMode.SNOW || mode == SeasonMode.LEAVES)) {
                    if (ageSec[i] >= lifeSec[i] && !leafDeparting[i]) { resetParticle(i, false); continue; }
                    x[i] += (float)Math.sin(timeSec * 0.22f + phase[i]) * 0.000012f;
                } else if (mode == SeasonMode.LEAVES) {
                    if (leafDeparting[i]) {
                        // A small gust and tumbling motion make the departure feel natural.
                        vyDpPerSec[i] += 34f * fallSpeedScale * dt;
                        vxDpPerSec[i] *= (1f - 0.10f * dt);
                        x[i] += (vxDpPerSec[i] * density * dt) / w;
                        y[i] += (vyDpPerSec[i] * density * dt) / h;
                        settledLeafAngleDeg[i] += (vxDpPerSec[i] >= 0f ? 1f : -1f)
                            * (105f + Math.abs(vxDpPerSec[i]) * 0.7f) * dt;
                    } else {
                        float windAmplitude = 34f;
                        float gustRate = 0.62f;
                        float turbulence = 12f;
                        float broadGust = (float)Math.sin(timeSec * gustRate + phase[i] * 0.22f);
                        float localGust = (float)Math.sin(timeSec * (gustRate * 2.8f) + phase[i] * 1.7f);
                        float flutter = (float)Math.sin(timeSec * 2.1f + phase[i] * 1.4f);
                        float windTarget = (broadGust * windAmplitude
                            + localGust * turbulence) * leavesWindScale;
                        vxDpPerSec[i] += (windTarget - vxDpPerSec[i]) * Math.min(1f, dt * 0.9f);
                        x[i] += ((vxDpPerSec[i] + flutter * turbulence * 0.35f) * density * dt) / w;
                        y[i] += (vyDpPerSec[i] * 0.8f * density * dt) / h;
                    }
                } else if (mode == SeasonMode.SNOW) {
                    float windAmplitude;
                    float gustRate;
                    float turbulence;
                    switch (snowStylePreset) {
                        case 1: windAmplitude = 34f; gustRate = 0.62f; turbulence = 12f; break;
                        case 2: windAmplitude = 9f; gustRate = 0.28f; turbulence = 3f; break;
                        case 3: windAmplitude = 62f; gustRate = 0.92f; turbulence = 20f; break;
                        default: windAmplitude = 5f; gustRate = 0.34f; turbulence = 2f; break;
                    }
                    float broadGust = (float)Math.sin(timeSec * gustRate + phase[i] * 0.22f);
                    float localGust = (float)Math.sin(timeSec * (gustRate * 2.7f) + phase[i] * 1.7f);
                    float windTarget = broadGust * windAmplitude + localGust * turbulence;
                    vxDpPerSec[i] += (windTarget - vxDpPerSec[i]) * Math.min(1f, dt * (snowStylePreset == 3 ? 1.8f : 1.15f));
                    x[i] += (vxDpPerSec[i] * density * dt) / w;
                    y[i] += (vyDpPerSec[i] * density * dt) / h;
                } else {
                    float swayWave = (float) Math.cos(timeSec * 1.7f + phase[i]);
                    x[i] += ((vxDpPerSec[i] * swayWave) * density * dt) / w;
                    y[i] += (vyDpPerSec[i] * density * dt) / h;
                }
                    if (((mode == SeasonMode.LEAVES && leafBoundaryInteraction) || (mode == SeasonMode.SNOW && landingPileEnabled))
                            && !settled[i] && !leafDeparting[i]) {
                        boolean landed = mode == SeasonMode.LEAVES
                            ? settleOnBottomScatter(i, w, h, timeSec)
                            : settleOnPile(i, w, h, 0.90f);
                        if (landed) {
                            // Give leaves a substantial settled period before their
                            // final 2.5-second drift off the bottom of the viewport.
                            float restingLifetime = Math.max(10f,
                                (12f + rng.nextFloat() * 12f) * lifetimeScale);
                            if (leafInitialScatter[i]) {
                                // Spread the first wave across the full resting phase.
                                // Early landers begin cycling again while later leaves
                                // are still falling, preventing an empty upper band.
                                restingLifetime = 3f + rng.nextFloat() * Math.max(0f, restingLifetime - 3f);
                                leafInitialScatter[i] = false;
                            }
                            lifeSec[i] = ageSec[i] + restingLifetime;
                        }
                    } else if (y[i] > (mode == SeasonMode.LEAVES ? 1.20f : 1.06f)) {
                        // Departing leaves clear the bottom edge before respawning.
                        resetParticle(i, false);
                    }
                    if (!settled[i]) {
                        if (x[i] < -0.06f) x[i] = 1.06f;
                        else if (x[i] > 1.06f) x[i] = -0.06f;
                    }
                }

                int baseColor = colorForParticle(paletteIndex[i], mode == SeasonMode.BIRTHDAY && i < birthdayBalloonCount);
                if (mode == SeasonMode.HALLOWEEN) {
                    if (shapeVariant[i] == 0) baseColor = Color.rgb(255, 115, 20);
                    else if (shapeVariant[i] == 1) baseColor = (i % 4 == 0)
                        ? Color.rgb(35, 25, 48) : Color.rgb(138, 63, 235);
                    else baseColor = Color.rgb(248, 246, 255);
                }
                int a = Math.max(18, Math.min(255, Math.round(alpha[i] * dimFactor)));
                if (mode == SeasonMode.HALLOWEEN && shapeVariant[i] == 2) a = Math.min(a, 145);
                if (mode == SeasonMode.EASTER) a = Math.round(255f * dimFactor * (easterFading[i] ? Math.max(0f, 1f - easterFadeSec[i] / 1.8f) : 1f));
                if (mode == SeasonMode.BIRTHDAY) a = Math.round(a * 0.82f);
                paint.setColor(Color.argb(a, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)));

                float px = x[i] * w;
                float py = y[i] * h;
                float r = effectiveRadiusPx(i);
                drawParticleShape(canvas, i, px, py, r, timeSec);
            }
        }

        if (mode == SeasonMode.EASTER) resolveEasterEggCollisions(w, h, dt);

        long elapsed = SystemClock.uptimeMillis() - now;
        long delay = Math.max(0L, FRAME_MIN_MS - elapsed);
        if (delay == 0L) postInvalidateOnAnimation();
        else postInvalidateDelayed(delay);
    }

    // Resolve egg-to-egg contacts after integration. The small active egg count
    // keeps this O(n^2) solver inexpensive, while allowing a fresh impact to
    // nudge and wake eggs that were already resting in the pile.
    // Four deliberately different contact models for side-by-side kiosk testing.
    // Variant 0: soft impacts, strong damping, conservative settling.
    // Variant 1: lively impacts with stronger tangential friction and roll.
    // Variant 2: multi-pass positional solver for a denser, more stable pile.
    // Variant 3: low-bounce contacts with pronounced rolling friction.
    private void resolveEasterEggCollisions(int w, int h, float dt) {
        if (!landingPileEnabled || mode != SeasonMode.EASTER) return;
        final int variant = easterQualityPreset;
        final int passes = variant == 0 ? 2 : (variant == 1 ? 3 : (variant == 2 ? 4 : (variant == 3 ? 3 : 4)));
        final float restitution = variant == 0 ? 0.025f : (variant == 1 ? 0.018f : (variant == 2 ? 0.025f : (variant == 3 ? 0.012f : 0.020f)));
        final float friction = variant == 0 ? 0.22f : (variant == 1 ? 0.18f : (variant == 2 ? 0.26f : (variant == 3 ? 0.30f : 0.22f)));
        final float correction = variant == 0 ? 0.62f : (variant == 1 ? 0.56f : (variant == 2 ? 0.64f : (variant == 3 ? 0.52f : 0.60f)));

        for (int pass = 0; pass < passes; pass++) {
            for (int i = 0; i < activeParticleCount; i++) {
                if (easterSpawnDelaySec[i] > 0f || particleSpawnDelaySec[i] > 0f) continue;
                for (int j = i + 1; j < activeParticleCount; j++) {
                    if (easterSpawnDelaySec[j] > 0f || particleSpawnDelaySec[j] > 0f) continue;
                    boolean movingI = !settled[i] && easterRollSec[i] <= 0f;
                    boolean movingJ = !settled[j] && easterRollSec[j] <= 0f;
                    if (!movingI && !movingJ) continue;
                    float dx = (x[j] - x[i]) * w;
                    float dy = (y[j] - y[i]) * h;
                    if (dx * dx + dy * dy < 0.001f) continue;

                    // Sample support axes around both rotated ellipses. Each
                    // projection uses the exact support function for that ellipse.
                    float bestOverlap = Float.MAX_VALUE, bestNx = 0f, bestNy = 0f;
                    boolean separated = false;
                    for (int owner = 0; owner < 2 && !separated; owner++) {
                        int body = owner == 0 ? i : j;
                        float angle = (float)Math.toRadians(easterTiltDeg[body]);
                        for (int sample = 0; sample < 8; sample++) {
                            float axisAngle = angle + sample * ((float)Math.PI / 8f);
                            float ax = (float)Math.cos(axisAngle), ay = (float)Math.sin(axisAngle);
                            float overlap = easterEllipseProjection(i, ax, ay)
                                + easterEllipseProjection(j, ax, ay) - Math.abs(dx * ax + dy * ay);
                            if (overlap <= 0f) { separated = true; break; }
                            if (overlap < bestOverlap) {
                                bestOverlap = overlap;
                                float sign = dx * ax + dy * ay >= 0f ? 1f : -1f;
                                bestNx = ax * sign; bestNy = ay * sign;
                            }
                        }
                    }
                    if (separated || bestOverlap == Float.MAX_VALUE) continue;
                    float invI = movingI ? 1f : 0f, invJ = movingJ ? 1f : 0f;
                    float invTotal = invI + invJ;
                    float move = bestOverlap * correction;
                    if (movingI) {
                        x[i] -= bestNx * move * invI / invTotal / Math.max(1f, w);
                        y[i] -= bestNy * move * invI / invTotal / Math.max(1f, h);
                    }
                    if (movingJ) {
                        x[j] += bestNx * move * invJ / invTotal / Math.max(1f, w);
                        y[j] += bestNy * move * invJ / invTotal / Math.max(1f, h);
                    }
                    float relativeX = vxDpPerSec[j] - vxDpPerSec[i];
                    float relativeY = vyDpPerSec[j] - vyDpPerSec[i];
                    float normalSpeed = relativeX * bestNx + relativeY * bestNy;
                    if (normalSpeed < 0f) {
                        float impulse = -(1f + restitution) * normalSpeed / invTotal;
                        if (movingI) { vxDpPerSec[i] -= impulse * bestNx; vyDpPerSec[i] -= impulse * bestNy; }
                        if (movingJ) { vxDpPerSec[j] += impulse * bestNx; vyDpPerSec[j] += impulse * bestNy; }
                        float tx = -bestNy, ty = bestNx;
                        float tangentSpeed = relativeX * tx + relativeY * ty;
                        float tangentImpulse = Math.max(-Math.abs(impulse) * friction,
                            Math.min(Math.abs(impulse) * friction, -tangentSpeed / invTotal));
                        if (movingI) {
                            vxDpPerSec[i] -= tangentImpulse * tx; vyDpPerSec[i] -= tangentImpulse * ty;
                            applyEasterContactTorque(i, -tx * tangentImpulse, -ty * tangentImpulse, bestNx, bestNy);
                        }
                        if (movingJ) {
                            vxDpPerSec[j] += tangentImpulse * tx; vyDpPerSec[j] += tangentImpulse * ty;
                            applyEasterContactTorque(j, tx * tangentImpulse, ty * tangentImpulse, -bestNx, -bestNy);
                        }
                    }
                    if (movingI && !movingJ) easterAngularVelocity[i] *= Math.max(0f, 1f - 18f * dt);
                    if (movingJ && !movingI) easterAngularVelocity[j] *= Math.max(0f, 1f - 18f * dt);
                }
            }
        }
    }

    // Convert the tangential contact impulse into angular velocity using
    // the ellipse's actual surface lever arm and moment of inertia. This lets
    // another egg's friction/contact force resist or drive a floor roll.
    private void applyEasterContactTorque(int index, float impulseX, float impulseY,
            float directionX, float directionY) {
        float angle = (float)Math.toRadians(easterTiltDeg[index]);
        float ux = (float)Math.cos(angle), uy = (float)Math.sin(angle);
        float vx = -uy, vy = ux;
        float a = effectiveRadiusPx(index) * 0.85f;
        float b = effectiveRadiusPx(index) * 1.15f;
        float alongA = directionX * ux + directionY * uy;
        float alongB = directionX * vx + directionY * vy;
        float denominator = (float)Math.sqrt(a * a * alongA * alongA + b * b * alongB * alongB);
        float rx = (a * a * alongA * ux + b * b * alongB * vx) / Math.max(1f, denominator);
        float ry = (a * a * alongA * uy + b * b * alongB * vy) / Math.max(1f, denominator);
        float inertiaPerMass = 0.5f * (a * a + b * b);
        float angularImpulseRad = (rx * impulseY - ry * impulseX) / Math.max(1f, inertiaPerMass);
        easterAngularVelocity[index] += angularImpulseRad * 57.29578f;
    }

    private float easterEllipseProjection(int index, float axisX, float axisY) {
        float a = effectiveRadiusPx(index) * 0.85f;
        float b = effectiveRadiusPx(index) * 1.15f;
        float angle = (float)Math.toRadians(easterTiltDeg[index]);
        float ux = (float)Math.cos(angle), uy = (float)Math.sin(angle);
        float alongMajor = axisX * ux + axisY * uy;
        float alongMinor = -axisX * uy + axisY * ux;
        return (float)Math.sqrt(a * a * alongMajor * alongMajor + b * b * alongMinor * alongMinor);
    }

    private float easterGroundSupportRadius(int index) {
        float angle = (float)Math.toRadians(easterTiltDeg[index]);
        float a = effectiveRadiusPx(index) * 0.85f;
        float b = effectiveRadiusPx(index) * 1.15f;
        float sin = (float)Math.sin(angle), cos = (float)Math.cos(angle);
        return (float)Math.sqrt(a * a * sin * sin + b * b * cos * cos);
    }

    private boolean settleEasterOnGround(int index, int w, int h) {
        float supportRadius = easterGroundSupportRadius(index);
        if (y[index] < 1f - supportRadius / Math.max(1f, h)) return false;
        float horizontalRadius = easterEllipseProjection(index, 1f, 0f);
        float rx = horizontalRadius / Math.max(1f, w);
        x[index] = Math.max(rx, Math.min(1f - rx, x[index]));
        y[index] = 1f - supportRadius / Math.max(1f, h);
        vyDpPerSec[index] = 0f;
        supportIndex[index] = -1;
        return true;
    }

    // Gravity acts through the egg centre of mass, not through the floor
    // contact. For a tilted ellipse this creates a torque about the support
    // point, driving an unsupported egg away from the unstable upright pose.
    private void updateEasterGroundRoll(int index, int w, int h, float dt) {
        float angle = (float)Math.toRadians(easterTiltDeg[index]);
        float sin = (float)Math.sin(angle);
        float cos = (float)Math.cos(angle);
        float a = effectiveRadiusPx(index) * 0.85f;
        float b = effectiveRadiusPx(index) * 1.15f;
        float support = easterGroundSupportRadius(index);
        float contactX = ((a * a) - (b * b)) * sin * cos / Math.max(1f, support);
        float inertiaPerMass = 0.5f * (a * a + b * b);
        float gravityPx = 185f * fallSpeedScale * density;
        float angularAccelerationRad = -(gravityPx * contactX) / Math.max(1f, inertiaPerMass);

        // Other eggs can load the shell away from the floor contact. Include
        // their off-centre normal forces in the same torque balance instead
        // of allowing the floor-only torque to roll through an upper support.
        angularAccelerationRad += easterNeighbourContactTorque(index, w, h, a, b, dt)
            / Math.max(1f, inertiaPerMass);
        float angularAccelerationDeg = angularAccelerationRad * 57.29578f;

        // Floor and egg contacts dissipate energy; no target angle is imposed.
        easterAngularVelocity[index] += angularAccelerationDeg * dt;
        float rollingDamping = easterQualityPreset == 3 ? 2.8f : 1.9f;
        easterAngularVelocity[index] *= Math.max(0f, 1f - rollingDamping * dt);
        easterTiltDeg[index] += easterAngularVelocity[index] * dt;

        float supportDp = support / Math.max(0.1f, density);
        float omegaRad = easterAngularVelocity[index] * 0.017453292f;
        vxDpPerSec[index] = omegaRad * supportDp;
        x[index] += (vxDpPerSec[index] * density * dt) / Math.max(1f, w);
        float horizontalRadius = easterEllipseProjection(index, 1f, 0f);
        float rx = horizontalRadius / Math.max(1f, w);
        x[index] = Math.max(rx, Math.min(1f - rx, x[index]));
        y[index] = 1f - easterGroundSupportRadius(index) / Math.max(1f, h);

        // Only park it once it has reached the low-energy, broad-side-up
        // equilibrium. An upright or steeply tilted egg is never frozen here.
        float halfTurn = ((easterTiltDeg[index] % 180f) + 180f) % 180f;
        float distanceFromSide = Math.min(Math.abs(halfTurn - 90f),
            Math.min(halfTurn, 180f - halfTurn));
        if (distanceFromSide < 9f && Math.abs(easterAngularVelocity[index]) < 5f) {
            easterRestSec[index] += dt;
            if (easterRestSec[index] > 0.45f) {
                easterGroundContact[index] = false;
                settled[index] = true;
                easterSettled[index] = true;
                easterAngularVelocity[index] = 0f;
                vxDpPerSec[index] = 0f;
                vyDpPerSec[index] = 0f;
            }
        } else {
            easterRestSec[index] = 0f;
        }
    }

    // Approximate the normal-load torque from neighbouring eggs touching
    // this ground-supported egg. The contact point is the ellipse support
    // point in the neighbour direction; force acts in the opposite direction.
    // Only settled neighbours contribute sustained support loads here. Moving
    // impacts continue to be handled by the collision impulse solver.
    private float easterNeighbourContactTorque(int index, int w, int h, float a, float b, float dt) {
        float torque = 0f;
        float cx = x[index] * w;
        float cy = y[index] * h;
        float angle = (float)Math.toRadians(easterTiltDeg[index]);
        float cos = (float)Math.cos(angle);
        float sin = (float)Math.sin(angle);
        float load = 185f * fallSpeedScale * density * 0.75f;

        for (int j = 0; j < activeParticleCount; j++) {
            if (j == index || easterFading[j]
                    || easterSpawnDelaySec[j] > 0f || particleSpawnDelaySec[j] > 0f) continue;
            // A slow-moving egg can still be a load-bearing contact during
            // a brief pause in the pile; fast impacts are handled separately.
            if (!settled[j] && (Math.abs(vxDpPerSec[j]) > 18f
                    || Math.abs(vyDpPerSec[j]) > 18f)) continue;
            float dx = x[j] * w - cx;
            float dy = y[j] * h - cy;
            float distance = (float)Math.sqrt(dx * dx + dy * dy);
            if (distance < 0.001f) continue;
            float nx = dx / distance;
            float ny = dy / distance;
            // Only neighbours above/along the upper half can press down on
            // this egg. The floor handles the lower support reaction.
            if (ny > 0.15f) continue;

            float otherA = effectiveRadiusPx(j) * 0.85f;
            float otherB = effectiveRadiusPx(j) * 1.15f;
            float otherAngle = (float)Math.toRadians(easterTiltDeg[j]);
            float otherCos = (float)Math.cos(otherAngle);
            float otherSin = (float)Math.sin(otherAngle);
            float ownProjection = easterEllipseProjection(index, nx, ny);
            float otherProjection = (float)Math.sqrt(
                otherA * otherA * (nx * otherCos + ny * otherSin) * (nx * otherCos + ny * otherSin)
                + otherB * otherB * (-nx * otherSin + ny * otherCos) * (-nx * otherSin + ny * otherCos));
            if (distance > ownProjection + otherProjection + 2f * density) continue;

            float localX = nx * cos + ny * sin;
            float localY = -nx * sin + ny * cos;
            float denom = (float)Math.sqrt(a * a * localX * localX + b * b * localY * localY);
            if (denom < 0.001f) continue;
            float rxLocal = a * a * localX / denom;
            float ryLocal = b * b * localY / denom;
            float rx = rxLocal * cos - ryLocal * sin;
            float ry = rxLocal * sin + ryLocal * cos;

            // The neighbour pushes opposite its centre direction. Scale the
            // supported load by its vertical component, and cap per neighbour
            // so several contacts cannot inject unbounded angular energy.
            float force = Math.min(load, load * Math.max(0f, -ny));
            // Static/near-static shell friction resists continued rotation.
            easterAngularVelocity[index] *= Math.max(0f, 1f - 2.0f * dt);
            float fx = -nx * force;
            float fy = -ny * force;
            torque += rx * fy - ry * fx;
        }
        return torque;
    }

    // Preserve the existing three-argument entry point for Easter and Halloween.
    // Screen-space rotation follows horizontal travel: rightward motion is
    // clockwise (positive canvas rotation), leftward motion counter-clockwise.
    // The rolling relation is omega = v / r, converted to degrees per second.
    private void applyEasterTravelSpin(int index) {
        applyEasterTravelSpin(index, vxDpPerSec[index]);
    }

    private void applyEasterTravelSpin(int index, float horizontalSpeedDpPerSec) {
        float radiusDp = Math.max(1f, effectiveRadiusPx(index) / Math.max(0.1f, density));
        float spinDegPerSec = (horizontalSpeedDpPerSec / radiusDp) * 57.29578f;
        easterAngularVelocity[index] = Math.max(-360f, Math.min(360f, spinDegPerSec));
    }

    private boolean settleOnBottomScatter(int index, int w, int h) {
        return settleOnBottomScatter(index, w, h, 0f);
    }

    private boolean settleOnBottomScatter(int index, int w, int h, float timeSec) {
        float radius = effectiveRadiusPx(index);
        float rx = radius / Math.max(1f, w);
        float ry = radius / Math.max(1f, h);
        if (y[index] < 1f - ry * 1.05f) return false;

        // Preserve the exact horizontal landing point and the leaf's in-flight angle.
        // Only clamp vertically to the ground contact point; do not scatter on impact.
        x[index] = Math.max(rx, Math.min(1f - rx, x[index]));
        y[index] = 1f - ry;
        settledLeafAngleDeg[index] = (float)Math.sin(timeSec * 1.1f + phase[index]) * 38f
            + (float)Math.sin(timeSec * 2.2f + phase[index]) * 13f;
        vyDpPerSec[index] = 0f;
        vxDpPerSec[index] = 0f;
        settled[index] = true;
        supportIndex[index] = -1;
        return true;
    }

    private boolean settleOnPile(int index, int w, int h, float pileLimit) {
        float radius = effectiveRadiusPx(index) * 0.82f;
        float rx = radius / Math.max(1f, w);
        float ry = radius / Math.max(1f, h);
        float particleHeightPx = radius * 2f;
        float stackMultiplier = easterQualityPreset == 1 ? 6f
            : (easterQualityPreset == 2 ? 7f : (easterQualityPreset == 3 ? 8f : 6.5f));
        float maxStackHeightPx = Math.min(h * 0.70f, particleHeightPx * stackMultiplier);
        float stackTopY = 1f - maxStackHeightPx / Math.max(1f, h);

        // Ground is the fallback support. The egg keeps its incoming x position;
        // it is not pulled sideways into an artificial pre-arranged slot.
        float groundY = 1f - ry;
        float contactY = groundY;
        int support = -1;
        float nearestHorizontal = Float.MAX_VALUE;

        for (int n = 0; n < activeParticleCount; n++) {
            if (n == index || !settled[n] || easterRollSec[n] > 0f) continue;
            float dx = (x[index] - x[n]) * w;
            float otherRadius = effectiveRadiusPx(n) * 0.82f;
            float contactDistance = radius + otherRadius;
            if (Math.abs(dx) >= contactDistance) continue;

            // Circle-contact approximation: solve the vertical separation from
            // the actual horizontal offset. This avoids snapping eggs together.
            float vertical = (float) Math.sqrt(Math.max(0f,
                contactDistance * contactDistance - dx * dx));
            float candidateY = y[n] - vertical / Math.max(1f, h);
            if (candidateY < stackTopY || candidateY <= 0.02f) continue;
            if (y[index] >= candidateY && Math.abs(dx) < nearestHorizontal) {
                nearestHorizontal = Math.abs(dx);
                contactY = candidateY;
                support = n;
            }
        }

        if (support < 0 && y[index] < groundY) return false;
        x[index] = Math.max(rx, Math.min(1f - rx, x[index]));
        y[index] = Math.max(ry, contactY);
        vyDpPerSec[index] = 0f;
        vxDpPerSec[index] = 0f;
        settled[index] = true;
        supportIndex[index] = support;
        return true;
    }

    private void drawFireworks(Canvas canvas, int w, int h, float dt, float dimFactor) {
        drawFireworkSlot(canvas, w, h, dt, dimFactor, 0);
        drawFireworkSlot(canvas, w, h, dt, dimFactor, 1);
    }

    private void drawFireworkSlot(Canvas canvas, int w, int h, float dt, float dimFactor, int slot) {
        int base = slot * FIREWORK_SLOT_CAPACITY;
        int sparkCount = fireworkSparkCount();

        fireworkTimerSec[slot] += dt;
        int[] pal = FIREWORK_PALETTES[currentPaletteIdx[slot] % FIREWORK_PALETTES.length];
        int leadColor = pal[0];

        if (fireworkPhase[slot] == 0) {
            float progress = Math.min(1f, fireworkTimerSec[slot] / 0.72f);
            float startX = 0.5f;
            float startY = 1.05f;
            float controlX = 0.5f + (rocketTargetX[slot] - 0.5f) * 0.72f;
            float controlY = 0.57f - Math.abs(rocketTargetX[slot] - 0.5f) * 0.10f;
            float inverse = 1f - progress;
            rocketX[slot] = inverse * inverse * startX + 2f * inverse * progress * controlX
                + progress * progress * rocketTargetX[slot];
            rocketY[slot] = inverse * inverse * startY + 2f * inverse * progress * controlY
                + progress * progress * rocketTargetY[slot];

            for (int t = 5; t >= 0; t--) {
                float trailProgress = Math.max(0f, progress - t * 0.055f);
                float trailInverse = 1f - trailProgress;
                float tx = trailInverse * trailInverse * startX + 2f * trailInverse * trailProgress * controlX
                    + trailProgress * trailProgress * rocketTargetX[slot];
                float ty = trailInverse * trailInverse * startY + 2f * trailInverse * trailProgress * controlY
                    + trailProgress * trailProgress * rocketTargetY[slot];
                int trailAlpha = Math.max(30, Math.min(255, Math.round((245f - t * 38f) * dimFactor)));
                paint.setColor(Color.argb(trailAlpha, Color.red(leadColor), Color.green(leadColor), Color.blue(leadColor)));
                float rad = Math.max(2.5f, (4.8f - t * 0.55f) * sizeScale * density);
                canvas.drawCircle(tx * w, ty * h, rad, paint);
            }

            if (progress >= 1f) {
                rocketX[slot] = rocketTargetX[slot];
                rocketY[slot] = rocketTargetY[slot];
                fireworkPhase[slot] = 1;
                fireworkTimerSec[slot] = 0f;
            }
        } else if (fireworkPhase[slot] == 1) {
            int pulseAlpha = Math.max(60, Math.min(255, Math.round(255f * dimFactor)));
            paint.setColor(Color.argb(pulseAlpha, 255, 255, 255));
            canvas.drawCircle(rocketX[slot] * w, rocketY[slot] * h, 5.2f * sizeScale * density, paint);
            if (fireworkTimerSec[slot] >= 0.14f) {
                fireworkPhase[slot] = 2;
                fireworkTimerSec[slot] = 0f;
                triggerBurstSparks(slot);
            }
        } else if (fireworkPhase[slot] == 2) {
            boolean anyAlive = false;
            for (int i = base; i < base + sparkCount; i++) {
                ageSec[i] += dt;
                if (ageSec[i] < sparkDelaySec[i]) {
                    anyAlive = true;
                    continue;
                }
                float activeAge = ageSec[i] - sparkDelaySec[i];
                if (activeAge >= lifeSec[i]) continue;
                anyAlive = true;

                vyDpPerSec[i] *= (1f - 0.48f * dt);
                vyDpPerSec[i] += 42f * fallSpeedScale * dt;
                vxDpPerSec[i] *= (1f - 0.48f * dt);
                x[i] += (vxDpPerSec[i] * density * dt) / w;
                y[i] += (vyDpPerSec[i] * density * dt) / h;
                // Simulated depth: particles grow brighter/larger as they approach,
                // and shrink as they recede, while retaining their burst trajectory.
                sparkDepth[i] += sparkDepthVelocity[i] * dt;
                if (sparkDepth[i] > 1f) {
                    sparkDepth[i] = 1f;
                    sparkDepthVelocity[i] = -Math.abs(sparkDepthVelocity[i]) * 0.72f;
                } else if (sparkDepth[i] < -1f) {
                    sparkDepth[i] = -1f;
                    sparkDepthVelocity[i] = Math.abs(sparkDepthVelocity[i]) * 0.72f;
                }
                float depthScale = 1f + sparkDepth[i] * 0.52f;

                float lifeRatio = activeAge / Math.max(0.25f, lifeSec[i]);
                float fade = (lifeRatio < 0.45f)
                    ? 1.0f
                    : Math.max(0f, 1.0f - ((lifeRatio - 0.45f) / 0.55f));
                int sparkColor = pal[paletteIndex[i] % pal.length];
                int a = Math.max(0, Math.min(255, Math.round(255f * dimFactor * fade
                    * (0.82f + Math.max(0f, sparkDepth[i]) * 0.18f))));
                paint.setColor(Color.argb(a, Color.red(sparkColor), Color.green(sparkColor), Color.blue(sparkColor)));

                float r = (2.8f + (i % 3) * 0.9f) * sizeScale * density * depthScale;
                if (fireworksQuality == 0) {
                    paint.setColor(Color.argb(Math.max(0, a / 5), Color.red(sparkColor), Color.green(sparkColor), Color.blue(sparkColor)));
                    canvas.drawCircle(x[i] * w, y[i] * h, r * 2.7f, paint);
                    paint.setColor(Color.argb(Math.max(0, a * 3 / 4), Color.red(sparkColor), Color.green(sparkColor), Color.blue(sparkColor)));
                    canvas.drawCircle(x[i] * w, y[i] * h, r * 1.25f, paint);
                    paint.setColor(Color.argb(a, 255, 255, 245));
                    canvas.drawCircle(x[i] * w, y[i] * h, Math.max(1f, r * 0.48f), paint);
                } else if (fireworksQuality == 1) {
                    paint.setColor(Color.argb(a, Color.red(sparkColor), Color.green(sparkColor), Color.blue(sparkColor)));
                    canvas.drawCircle(x[i] * w, y[i] * h, r, paint);
                    paint.setColor(Color.argb(a / 2, 255, 255, 245));
                    canvas.drawCircle(x[i] * w, y[i] * h, Math.max(0.8f, r * 0.38f), paint);
                } else {
                    paint.setColor(Color.argb(a, Color.red(sparkColor), Color.green(sparkColor), Color.blue(sparkColor)));
                    canvas.drawCircle(x[i] * w, y[i] * h, Math.max(0.8f, r * 0.78f), paint);
                }

                // Most main sparks shed one short-lived glitter fragment.
                if (fireworksQuality == 0 && !fragmentSpawned[i] && activeAge >= lifeSec[i] * (0.38f + (i % 5) * 0.07f) && (i % 4 != 0)) {
                    fragmentSpawned[i] = true;
                    double fragmentAngle = rng.nextDouble() * Math.PI * 2.0;
                    float fragmentSpeed = 28f + rng.nextFloat() * 82f;
                    fragmentX[i] = x[i];
                    fragmentY[i] = y[i];
                    fragmentVx[i] = vxDpPerSec[i] * 0.18f + (float) Math.cos(fragmentAngle) * fragmentSpeed;
                    fragmentVy[i] = vyDpPerSec[i] * 0.18f + (float) Math.sin(fragmentAngle) * fragmentSpeed;
                    fragmentAge[i] = 0f;
                    fragmentLife[i] = 0.38f + rng.nextFloat() * 0.48f;
                    fragmentPalette[i] = paletteIndex[i];
                }
            }

            // Secondary glitter is slower and fades quickly.
            if (fireworksQuality == 0) for (int i = base; i < base + sparkCount; i++) {
                if (!fragmentSpawned[i] || fragmentAge[i] >= fragmentLife[i]) continue;
                fragmentAge[i] += dt;
                fragmentVx[i] *= (1f - 0.25f * dt);
                fragmentVy[i] *= (1f - 0.25f * dt);
                fragmentVy[i] += 300f * fallSpeedScale * dt;
                fragmentX[i] += (fragmentVx[i] * density * dt) / w;
                fragmentY[i] += (fragmentVy[i] * density * dt) / h;
                float fragmentFade = Math.max(0f, 1f - fragmentAge[i] / fragmentLife[i]);
                int fragmentColor = pal[fragmentPalette[i] % pal.length];
                int fragmentAlpha = Math.round(230f * dimFactor * fragmentFade);
                float fragmentRadius = Math.max(0.8f, (1.2f + (i % 3) * 0.35f) * sizeScale * density);
                paint.setColor(Color.argb(fragmentAlpha, 255, 255, 250));
                canvas.drawCircle(fragmentX[i] * w, fragmentY[i] * h, fragmentRadius * 1.8f, paint);
                paint.setColor(Color.argb(fragmentAlpha, Color.red(fragmentColor), Color.green(fragmentColor), Color.blue(fragmentColor)));
                canvas.drawCircle(fragmentX[i] * w, fragmentY[i] * h, fragmentRadius, paint);
            }

            if (!anyAlive || fireworkTimerSec[slot] >= 2.8f) {
                fireworkPhase[slot] = 3;
                fireworkTimerSec[slot] = 0f;
                nextFireworkDelaySec[slot] = ((rng.nextFloat() < 0.32f)
                    ? 0.18f + rng.nextFloat() * 0.38f
                    : 0.75f + rng.nextFloat() * 2.0f) * spawnIntervalScale;
            }
        } else {
            if (fireworkTimerSec[slot] >= nextFireworkDelaySec[slot]) {
                if (slot == 0 || rng.nextFloat() < 0.34f) {
                    startNewFireworkCycle(slot, false);
                } else {
                    fireworkTimerSec[slot] = 0f;
                    nextFireworkDelaySec[slot] = 0.55f + rng.nextFloat() * 1.75f;
                }
            }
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
            return r * (shapeVariant[i] == 0 ? 4.0f * pumpkinSizeScale : (shapeVariant[i] == 1 ? 2.8f * batSizeScale : 2.8f * ghostSizeScale));
        }
        if (mode == SeasonMode.EASTER) return r * 3.0f;
        if (mode == SeasonMode.LEAVES) return r * 1.35f;
        if (mode == SeasonMode.BIRTHDAY && i < birthdayBalloonCount) {
            return baseSizeDp[i] * 6.2f * balloonTypeSizeScale * density;
        }
        if (mode == SeasonMode.BIRTHDAY) return r * confettiSizeScale;
        return r;
    }

    private void drawParticleShape(Canvas canvas, int idx, float px, float py, float r, float timeSec) {
        switch (mode) {
            case SNOW:
                canvas.drawCircle(px, py, r, paint);
                break;
            case LEAVES: {
                canvas.save();
                float leafAngle = (settled[idx] || leafDeparting[idx]) ? settledLeafAngleDeg[idx] : (float)Math.sin(timeSec * 1.1f + phase[idx]) * 38f + (float)Math.sin(timeSec * 2.2f + phase[idx]) * 13f;
                canvas.rotate(leafAngle, px, py);
                float hl = r * (1.45f + (shapeVariant[idx] % 2) * 0.18f), hw = r * (0.48f + (shapeVariant[idx] % 3) * 0.08f);
                shapePath.reset(); shapePath.moveTo(px - hl, py);
                if (shapeVariant[idx] == 0) {
                    shapePath.quadTo(px - hl*.45f,py-hw*1.35f,px,py-hw); shapePath.quadTo(px+hl*.55f,py-hw*.72f,px+hl,py); shapePath.quadTo(px+hl*.55f,py+hw*.72f,px,py+hw); shapePath.quadTo(px-hl*.45f,py+hw*1.35f,px-hl,py);
                } else if (shapeVariant[idx] == 1) {
                    shapePath.cubicTo(px-hl*.55f,py-hw*1.7f,px+hl*.35f,py-hw*1.4f,px+hl,py); shapePath.cubicTo(px+hl*.35f,py+hw*1.4f,px-hl*.55f,py+hw*1.7f,px-hl,py);
                } else if (shapeVariant[idx] == 2) {
                    shapePath.quadTo(px-hl*.65f,py-hw*.75f,px-hl*.42f,py-hw*1.35f); shapePath.quadTo(px-hl*.1f,py-hw*.72f,px+hl*.15f,py-hw*1.3f); shapePath.quadTo(px+hl*.48f,py-hw*.65f,px+hl,py); shapePath.quadTo(px+hl*.48f,py+hw*.65f,px+hl*.15f,py+hw*1.3f); shapePath.quadTo(px-hl*.1f,py+hw*.72f,px-hl*.42f,py+hw*1.35f); shapePath.quadTo(px-hl*.65f,py+hw*.75f,px-hl,py);
                } else if (shapeVariant[idx] == 3) {
                    shapePath.cubicTo(px-hl*.45f,py-hw*1.45f,px+hl*.55f,py-hw*1.25f,px+hl,py); shapePath.cubicTo(px+hl*.55f,py+hw*1.25f,px-hl*.45f,py+hw*1.45f,px-hl,py);
                } else {
                    shapePath.quadTo(px-hl*.55f,py-hw*1.55f,px+hl*.15f,py-hw*.8f); shapePath.quadTo(px+hl*.72f,py-hw*.42f,px+hl,py); shapePath.quadTo(px+hl*.72f,py+hw*.42f,px+hl*.15f,py+hw*.8f); shapePath.quadTo(px-hl*.55f,py+hw*1.55f,px-hl,py);
                }
                shapePath.close(); canvas.drawPath(shapePath,paint);
                int lc=paint.getColor(); accentPaint.setColor(Color.argb(Color.alpha(lc),Math.max(0,Color.red(lc)-58),Math.max(0,Color.green(lc)-42),Math.max(0,Color.blue(lc)-28)));
                accentPaint.setStrokeWidth(Math.max(1.2f,r*.075f)); accentPaint.setStrokeCap(Paint.Cap.ROUND); accentPaint.setStyle(Paint.Style.STROKE);
                canvas.drawLine(px-hl*.78f,py,px+hl*.78f,py,accentPaint);
                for(int vein=0;vein<3;vein++){float t=-.45f+vein*.45f;float vx=px+t*hl;float side=(vein%2==0)?-1f:1f;canvas.drawLine(vx,py,vx+hl*.22f,py+side*hw*.62f,accentPaint);}
                accentPaint.setStyle(Paint.Style.FILL); canvas.restore(); break;
            }
            case HALLOWEEN:
                drawHalloweenShape(canvas, idx, px, py, r, timeSec);
                break;
            case EASTER:
                drawEasterEgg(canvas, idx, px, py, r, timeSec);
                break;
            case BIRTHDAY:
                if (idx < birthdayBalloonCount) {
                    if (balloonPopping[idx]) {
                        float popProgress = Math.min(1f, balloonPopAgeSec[idx] / 0.20f);
                        int original = paint.getColor();
                        // A quick inward collapse reads more like a balloon pop.
                        float popScale = Math.max(0.025f, 1f - popProgress * 0.975f);
                        int popAlpha = Color.alpha(original);
                        if (popProgress > 0.78f) {
                            popAlpha = Math.round(popAlpha * (1f - (popProgress - 0.78f) / 0.22f));
                        }
                        paint.setColor(Color.argb(popAlpha, Color.red(original), Color.green(original), Color.blue(original)));
                        canvas.save();
                        canvas.scale(popScale, popScale, px, py);
                        drawBalloon(canvas, px, py, r);
                        canvas.restore();
                        paint.setColor(original);
                    } else {
                        drawBalloon(canvas, px, py, r);
                    }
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
            drawDetailedBat(canvas, idx, px, py, r, timeSec);
            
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

    private void drawDetailedBat(Canvas canvas, int idx, float px, float py, float r, float timeSec) {
        int bodyColor = paint.getColor();
        // A bat's downstroke is quicker and more forceful than its recovery stroke.
        // The second harmonic makes the wingbeat asymmetric instead of a mechanical sine.
        float wingPhase = timeSec * 32.0f + phase[idx];
        float beat = (float)Math.sin(wingPhase) + 0.22f * (float)Math.sin(wingPhase * 2f - 0.65f);
        beat /= 1.12f;
        float wingAngle = beat * 43f;
        float wristFold = (1f - beat) * 11f;
        float bank = (float)Math.sin(timeSec * 0.58f + phase[idx] * 0.63f) * 10f;

        canvas.save();
        canvas.scale(vxDpPerSec[idx] < 0f ? -1f : 1f, 1f, px, py);
        canvas.rotate(bank, px, py);

        // Draw one articulated wing and mirror it. The shoulder stays anchored
        // while the wrist/finger fan changes shape through the stroke.
        for (int side = -1; side <= 1; side += 2) {
            canvas.save();
            canvas.rotate(side * (wingAngle + wristFold), px + side * r * 0.20f, py - r * 0.10f);
            canvas.scale(side, 1f, px, py);
            shapePath.reset();
            shapePath.moveTo(px + r * 0.20f, py - r * 0.10f);
            shapePath.cubicTo(px + r * 0.48f, py - r * 0.62f,
                px + r * 0.92f, py - r * 1.12f, px + r * 1.52f, py - r * 0.96f);
            shapePath.quadTo(px + r * 1.43f, py - r * 0.70f, px + r * 1.30f, py - r * 0.48f);
            shapePath.quadTo(px + r * 1.17f, py - r * 0.18f, px + r * 1.02f, py - r * 0.48f);
            shapePath.quadTo(px + r * 0.91f, py - r * 0.04f, px + r * 0.76f, py - r * 0.36f);
            shapePath.quadTo(px + r * 0.63f, py + r * 0.10f, px + r * 0.48f, py - r * 0.20f);
            shapePath.quadTo(px + r * 0.34f, py + r * 0.12f, px + r * 0.20f, py - r * 0.10f);
            shapePath.close();
            paint.setColor(Color.rgb(27, 21, 39));
            canvas.drawPath(shapePath, paint);

            // Finger bones and subtle membrane seams follow the wing fan.
            accentPaint.setColor(Color.argb(145, 112, 91, 139));
            accentPaint.setStrokeWidth(Math.max(0.8f, r * 0.032f));
            accentPaint.setStrokeCap(Paint.Cap.ROUND);
            accentPaint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(px + r * 0.25f, py - r * 0.08f, px + r * 1.43f, py - r * 0.88f, accentPaint);
            canvas.drawLine(px + r * 0.30f, py - r * 0.04f, px + r * 1.29f, py - r * 0.43f, accentPaint);
            canvas.drawLine(px + r * 0.38f, py, px + r * 1.00f, py - r * 0.42f, accentPaint);
            canvas.drawLine(px + r * 0.42f, py + r * 0.01f, px + r * 0.75f, py - r * 0.31f, accentPaint);
            accentPaint.setStyle(Paint.Style.FILL);
            canvas.restore();
        }

        // The torso follows the wingbeat with a small lift, while the head and
        // ears remain readable. The movement update uses this same beat for lift.
        float bodyBob = (float)Math.sin(wingPhase - 0.9f) * r * 0.045f;
        float by = py + bodyBob;
        paint.setColor(bodyColor);
        shapePath.reset();
        shapePath.moveTo(px - r * 0.24f, by - r * 0.42f);
        shapePath.lineTo(px - r * 0.39f, by - r * 0.96f);
        shapePath.lineTo(px - r * 0.07f, by - r * 0.72f);
        shapePath.quadTo(px, by - r * 0.82f, px + r * 0.07f, by - r * 0.72f);
        shapePath.lineTo(px + r * 0.39f, by - r * 0.96f);
        shapePath.lineTo(px + r * 0.24f, by - r * 0.42f);
        shapePath.cubicTo(px + r * 0.39f, by + r * 0.08f,
            px + r * 0.18f, by + r * 0.52f, px, by + r * 0.62f);
        shapePath.cubicTo(px - r * 0.18f, by + r * 0.52f,
            px - r * 0.39f, by + r * 0.08f, px - r * 0.24f, by - r * 0.42f);
        shapePath.close();
        canvas.drawPath(shapePath, paint);

        // Face, eyes, muzzle and small chest highlight.
        paint.setColor(Color.rgb(245, 185, 70));
        canvas.drawCircle(px - r * 0.13f, by - r * 0.36f, Math.max(0.9f, r * 0.055f), paint);
        canvas.drawCircle(px + r * 0.13f, by - r * 0.36f, Math.max(0.9f, r * 0.055f), paint);
        paint.setColor(Color.rgb(190, 142, 190));
        canvas.drawCircle(px, by - r * 0.12f, Math.max(0.8f, r * 0.06f), paint);
        paint.setColor(Color.argb(100, 185, 166, 205));
        ovalBounds.set(px - r * 0.10f, by + r * 0.05f, px + r * 0.10f, by + r * 0.45f);
        canvas.drawOval(ovalBounds, paint);
        paint.setColor(bodyColor);
        canvas.restore();
    }

    private void drawEasterEgg(Canvas canvas, int idx, float px, float py, float r, float timeSec) {
        canvas.save();
        float eggAngle = easterTiltDeg[idx];
        // Spin around the egg's own centre while airborne and on impact.
        canvas.rotate(eggAngle, px, py);
        ovalBounds.set(px - r * 0.85f, py - r * 1.15f, px + r * 0.85f, py + r * 1.15f);
        int base = paint.getColor();
        int baseAlpha = Color.alpha(base);
        if (true) {
            int light = Color.rgb(Math.min(255, Color.red(base) + 54), Math.min(255, Color.green(base) + 54), Math.min(255, Color.blue(base) + 54));
            int shade = Color.rgb(Math.max(0, Color.red(base) - 48), Math.max(0, Color.green(base) - 48), Math.max(0, Color.blue(base) - 48));
            paint.setShader(new LinearGradient(px - r, py - r, px + r, py + r,
                new int[] { light, base, shade }, null, Shader.TileMode.CLAMP));
        }
        canvas.drawOval(ovalBounds, paint);
        paint.setShader(null);

        // Keep decorative bands and spots clipped to the egg silhouette so
        // every design reads as painted onto a rounded shell.
        canvas.save();
        shapePath.reset();
        shapePath.addOval(ovalBounds, Path.Direction.CW);
        canvas.clipPath(shapePath);
        shapePath.reset();
        int patternColor = Color.argb(Math.min(baseAlpha, 220),
            Math.max(20, Color.red(base) - 70),
            Math.max(20, Color.green(base) - 70),
            Math.max(20, Color.blue(base) - 70));
        accentPaint.setColor(patternColor);
        accentPaint.setStyle(Paint.Style.STROKE);
        accentPaint.setStrokeCap(Paint.Cap.ROUND);
        accentPaint.setStrokeWidth(Math.max(1.5f, r * 0.12f));
        int pattern = shapeVariant[idx] % 4;
        if (pattern == 0) {
            canvas.drawLine(px - r, py - r * 0.34f, px + r, py - r * 0.34f, accentPaint);
            canvas.drawLine(px - r, py + r * 0.34f, px + r, py + r * 0.34f, accentPaint);
        } else if (pattern == 1) {
            for (int row = -1; row <= 1; row++) {
                for (int col = -1; col <= 1; col++) {
                    canvas.drawCircle(px + col * r * 0.42f, py + row * r * 0.48f,
                        Math.max(1.4f, r * 0.10f), accentPaint);
                }
            }
        } else if (pattern == 2) {
            for (int band = -1; band <= 1; band++) {
                float bandY = py + band * r * 0.52f;
                shapePath.reset();
                shapePath.moveTo(px - r, bandY);
                shapePath.cubicTo(px - r * 0.45f, bandY - r * 0.25f,
                    px - r * 0.10f, bandY + r * 0.25f, px + r, bandY);
                canvas.drawPath(shapePath, accentPaint);
            }
        } else {
            for (int band = -1; band <= 1; band++) {
                float bandY = py + band * r * 0.50f;
                canvas.drawCircle(px, bandY, r * 0.22f, accentPaint);
                canvas.drawCircle(px - r * 0.43f, bandY, r * 0.10f, accentPaint);
                canvas.drawCircle(px + r * 0.43f, bandY, r * 0.10f, accentPaint);
            }
        }
        canvas.restore();

        accentPaint.setStyle(Paint.Style.STROKE);
        accentPaint.setStrokeCap(Paint.Cap.ROUND);
        accentPaint.setStrokeJoin(Paint.Join.ROUND);
        accentPaint.setColor(Color.argb(Math.min(baseAlpha, true ? 205 : 235), 255, 255, 255));
        accentPaint.setStrokeWidth(Math.max(1.2f, r * (true ? 0.075f : 0.09f)));
        if (false) {
            canvas.drawLine(px - r * 0.72f, py - r * 0.42f, px + r * 0.72f, py - r * 0.42f, accentPaint);
            canvas.drawLine(px - r * 0.78f, py + r * 0.18f, px + r * 0.78f, py + r * 0.18f, accentPaint);
        } else {
            shapePath.reset();
            shapePath.moveTo(px - r * 0.72f, py - r * 0.42f);
            shapePath.lineTo(px - r * 0.38f, py - r * 0.60f);
            shapePath.lineTo(px, py - r * 0.42f);
            shapePath.lineTo(px + r * 0.38f, py - r * 0.60f);
            shapePath.lineTo(px + r * 0.72f, py - r * 0.42f);
            canvas.drawPath(shapePath, accentPaint);
            canvas.drawLine(px - r * 0.76f, py + r * 0.22f, px - r * 0.38f, py + r * 0.06f, accentPaint);
            canvas.drawLine(px - r * 0.38f, py + r * 0.06f, px, py + r * 0.22f, accentPaint);
            canvas.drawLine(px, py + r * 0.22f, px + r * 0.38f, py + r * 0.06f, accentPaint);
            canvas.drawLine(px + r * 0.38f, py + r * 0.06f, px + r * 0.76f, py + r * 0.22f, accentPaint);
        }
        accentPaint.setStyle(Paint.Style.FILL);
        float dot = Math.max(1.2f, r * 0.075f);
        canvas.drawCircle(px - r * 0.28f, py - r * 0.78f, dot, accentPaint);
        canvas.drawCircle(px + r * 0.28f, py + r * 0.55f, dot, accentPaint);
        if (true) {
            accentPaint.setColor(Color.argb(Math.min(baseAlpha, 125), 255, 255, 255));
            for (int speck = 0; speck < 5; speck++) {
                float sx = px + ((speck % 2 == 0) ? -1f : 1f) * r * (0.20f + (speck % 3) * 0.12f);
                float sy = py + r * (-0.12f + speck * 0.075f);
                canvas.drawCircle(sx, sy, Math.max(0.7f, r * 0.035f), accentPaint);
            }
            accentPaint.setStyle(Paint.Style.STROKE);
            accentPaint.setStrokeWidth(Math.max(1f, r * 0.055f));
            shapePath.reset();
            shapePath.moveTo(px - r * 0.42f, py - r * 0.94f);
            shapePath.cubicTo(px - r * 0.18f, py - r * 1.08f, px + r * 0.10f, py - r * 1.08f, px + r * 0.38f, py - r * 0.90f);
            canvas.drawPath(shapePath, accentPaint);
            accentPaint.setStyle(Paint.Style.FILL);
        }
        if (true) {
            accentPaint.setColor(Color.argb(Math.min(baseAlpha, 185), 255, 255, 255));
            canvas.drawCircle(px - r * 0.38f, py - r * 0.78f, Math.max(1.4f, r * 0.12f), accentPaint);
            canvas.drawCircle(px - r * 0.25f, py - r * 0.64f, Math.max(0.8f, r * 0.06f), accentPaint);
            accentPaint.setStyle(Paint.Style.STROKE);
            accentPaint.setStrokeWidth(Math.max(0.8f, r * 0.045f));
            canvas.drawOval(px - r * 0.57f, py - r * 0.16f, px + r * 0.57f, py + r * 0.03f, accentPaint);
            accentPaint.setStyle(Paint.Style.FILL);
        }
        canvas.restore();
    }

    private void drawBalloon(Canvas canvas, float px, float py, float r) {
        int previousColor = paint.getColor();
        int bodyAlpha = Color.alpha(previousColor);
        // Rounded pear-shaped latex body, narrowing naturally towards the neck.
        shapePath.reset();
        shapePath.moveTo(px, py + r * 0.92f);
        shapePath.cubicTo(px - r * 0.22f, py + r * 0.72f, px - r * 0.91f, py + r * 0.10f, px - r * 0.82f, py - r * 0.48f);
        shapePath.cubicTo(px - r * 0.76f, py - r * 1.34f, px + r * 0.76f, py - r * 1.34f, px + r * 0.82f, py - r * 0.48f);
        shapePath.cubicTo(px + r * 0.91f, py + r * 0.10f, px + r * 0.22f, py + r * 0.72f, px, py + r * 0.92f);
        shapePath.close();
        canvas.drawPath(shapePath, paint);
        // Keep the specular highlight clipped to the latex and draw it as a
        // narrow curved streak that follows the balloon's rounded shoulder.
        canvas.save();
        canvas.clipPath(shapePath);

        // Small tied neck and knot.
        shapePath.reset();
        shapePath.moveTo(px - r * 0.15f, py + r * 0.78f);
        shapePath.lineTo(px + r * 0.15f, py + r * 0.78f);
        shapePath.lineTo(px, py + r * 1.12f);
        shapePath.close();
        canvas.drawPath(shapePath, paint);
        canvas.drawCircle(px, py + r * 0.92f, Math.max(1.4f, r * 0.075f), paint);

        // Soft curved reflection rather than a hard outline highlight.
        accentPaint.setStyle(Paint.Style.FILL);
        accentPaint.setColor(Color.argb(Math.min(155, Math.round(bodyAlpha * 0.66f)), 255, 255, 255));
        accentPaint.setStyle(Paint.Style.STROKE);
        accentPaint.setStrokeCap(Paint.Cap.ROUND);
        accentPaint.setStrokeWidth(Math.max(1.4f, r * 0.13f));
        shapePath.reset();
        shapePath.moveTo(px - r * 0.57f, py - r * 0.12f);
        shapePath.cubicTo(px - r * 0.64f, py - r * 0.48f, px - r * 0.51f, py - r * 0.91f, px - r * 0.20f, py - r * 1.02f);
        canvas.drawPath(shapePath, accentPaint);
        accentPaint.setColor(Color.argb(Math.min(90, Math.round(bodyAlpha * 0.36f)), 255, 255, 255));
        accentPaint.setStrokeWidth(Math.max(0.8f, r * 0.065f));
        shapePath.reset();
        shapePath.moveTo(px - r * 0.39f, py - r * 0.22f);
        shapePath.cubicTo(px - r * 0.44f, py - r * 0.52f, px - r * 0.34f, py - r * 0.77f, px - r * 0.13f, py - r * 0.88f);
        canvas.drawPath(shapePath, accentPaint);
        canvas.restore();

        // Fine latex crease near the lower body and a gently curved string.
        accentPaint.setColor(Color.argb(Math.min(105, Math.round(bodyAlpha * 0.42f)), 255, 255, 255));
        accentPaint.setStyle(Paint.Style.STROKE);
        accentPaint.setStrokeWidth(Math.max(0.8f, r * 0.035f));
        shapePath.reset();
        shapePath.moveTo(px - r * 0.28f, py + r * 0.43f);
        shapePath.quadTo(px, py + r * 0.58f, px + r * 0.28f, py + r * 0.43f);
        canvas.drawPath(shapePath, accentPaint);
        accentPaint.setColor(Color.argb(Math.max(45, Math.min(125, Math.round(bodyAlpha * 0.58f))), 245, 245, 245));
        accentPaint.setStrokeWidth(Math.max(0.9f, r * 0.035f));
        shapePath.reset();
        shapePath.moveTo(px, py + r * 1.08f);
        shapePath.cubicTo(px - r * 0.12f, py + r * 1.42f, px + r * 0.14f, py + r * 1.72f, px + (float)Math.sin(py * 0.01f) * r * 0.12f, py + r * 2.05f);
        canvas.drawPath(shapePath, accentPaint);
        accentPaint.setStyle(Paint.Style.FILL);
        paint.setColor(previousColor);
    }

    private int colorForParticle(int slot) {
        return colorForParticle(slot, false);
    }

    private int colorForParticle(int slot, boolean birthdayBalloon) {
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
                switch (slot % 8) {
                    case 0: return Color.rgb(255, 145, 184);
                    case 1: return Color.rgb(65, 190, 205);
                    case 2: return Color.rgb(255, 205, 72);
                    case 3: return Color.rgb(166, 139, 235);
                    case 4: return Color.rgb(245, 177, 125);
                    case 5: return Color.rgb(118, 204, 151);
                    case 6: return Color.rgb(105, 164, 232);
                    default: return Color.rgb(246, 218, 155);
                }
            case BIRTHDAY:
                if (birthdayBalloon) {
                    switch (slot % 7) {
                        case 0: return Color.rgb(238, 45, 55);   // red
                        case 1: return Color.rgb(255, 132, 35);  // orange
                        case 2: return Color.rgb(255, 224, 45);  // yellow
                        case 3: return Color.rgb(55, 190, 85);   // green
                        case 4: return Color.rgb(40, 155, 235);  // blue
                        case 5: return Color.rgb(75, 75, 220);  // indigo
                        default: return Color.rgb(165, 75, 215); // violet
                    }
                }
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