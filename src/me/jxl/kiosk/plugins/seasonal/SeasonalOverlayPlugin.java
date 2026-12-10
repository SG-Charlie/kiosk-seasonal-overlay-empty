package me.jxl.kiosk.plugins.seasonal;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import me.jxl.kiosk.plugins.KioskPlugin;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.OverlayFactory;
import me.jxl.kiosk.plugins.OverlaySpec;
import me.jxl.kiosk.plugins.PluginHost;

public final class SeasonalOverlayPlugin implements KioskPlugin {
    private static final String OVERLAY_KEY = "seasonal_effects";

    private PluginHost host;
    private volatile boolean screensaverActive = false;
    private volatile boolean overlayShown = false;
    private volatile boolean nightMode = false;
    private volatile int nightTint = Color.WHITE;

    private volatile String configuredSeason = "Auto";
    private volatile boolean landingPileEnabled = false;
    private final EnumMap<SeasonalOverlayView.SeasonMode, Boolean> landingByMode = new EnumMap<>(SeasonalOverlayView.SeasonMode.class);
    private final EnumMap<SeasonalOverlayView.SeasonMode, Integer> particleCounts = new EnumMap<>(SeasonalOverlayView.SeasonMode.class);
    private volatile boolean balloonTopGatherEnabled = false;
    private volatile float balloonSizeScale = 1.0f;
    private volatile String birthdayRaw = "";
    private volatile boolean overrideDateEnabled = false;
    private volatile String overrideDateRaw = "12-25";

    private final EnumMap<SeasonalOverlayView.SeasonMode, Float> sizeScales =
        new EnumMap<>(SeasonalOverlayView.SeasonMode.class);

    private volatile SeasonalOverlayView.SeasonMode activeSeason = SeasonalOverlayView.SeasonMode.NONE;
    private volatile float activeSizeScale = 1.0f;
    private volatile SeasonalOverlayView activeView;

    public SeasonalOverlayPlugin() {
        for (SeasonalOverlayView.SeasonMode m : SeasonalOverlayView.SeasonMode.values()) {
            sizeScales.put(m, 1.0f);
            landingByMode.put(m, Boolean.FALSE);
            particleCounts.put(m, 140);
        }
    }

    @Override
    public synchronized void start(PluginHost host, Map<String, Object> settings) {
        this.host = host;
        applySettings(settings);
        trySubscribe("screensaver.state");
        trySubscribe("screensaver.appearance");
        queryInitialState();
        host.log("SeasonalOverlayPlugin started (" + activeSeason + ")");
    }

    @Override
    public synchronized void configure(Map<String, Object> settings) {
        applySettings(settings);
        pushStateToView();
        syncOverlayVisibility();
    }

    @Override
    public void execute(String command, Map<String, Object> arguments) {
        throw new IllegalArgumentException("Unknown command: " + command);
    }

    @Override
    public void onEvent(String event, Map<String, Object> payload) {
        recomputeSeasonAndSize();
        pushStateToView();
        if ("ks.screensaver.state".equals(event) || "screensaver.state".equals(event)) {
            screensaverActive = extractScreensaverActive(payload);
            syncOverlayVisibility();
        } else if ("ks.screensaver.appearance".equals(event) || "screensaver.appearance".equals(event)) {
            applyAppearance(payload);
        }
    }

    @Override
    public synchronized void stop() {
        screensaverActive = false;
        hideOverlaySafely();
        host = null;
    }

    private void applySettings(Map<String, Object> settings) {
        if (settings != null) {
            Object mode = settings.get("seasonMode");
            if (mode instanceof String) configuredSeason = (String) mode;
            landingPileEnabled = Boolean.TRUE.equals(settings.get("landingPileEnabled"));
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.SNOW, "snow");
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.LEAVES, "leaves");
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.HALLOWEEN, "halloween");
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.FIREWORKS, "newYear");
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.EASTER, "easter");
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.BIRTHDAY, "birthday");
            balloonTopGatherEnabled = Boolean.TRUE.equals(settings.get("balloonTopGatherEnabled"));
            balloonSizeScale = parseSizeScale(settings.get("balloonSize"));
            Object bday = settings.get("birthdayDate");
            if (bday instanceof String) birthdayRaw = ((String) bday).trim();
            overrideDateEnabled = Boolean.TRUE.equals(settings.get("overrideDateEnabled"));
            Object dateVal = settings.get("overrideDate");
            if (dateVal instanceof String) overrideDateRaw = ((String) dateVal).trim();

            sizeScales.put(SeasonalOverlayView.SeasonMode.SNOW, parseSizeScale(settings.get("snowSize")));
            sizeScales.put(SeasonalOverlayView.SeasonMode.LEAVES, parseSizeScale(settings.get("leavesSize")));
            sizeScales.put(SeasonalOverlayView.SeasonMode.HALLOWEEN, parseSizeScale(settings.get("halloweenSize")));
            sizeScales.put(SeasonalOverlayView.SeasonMode.FIREWORKS, parseSizeScale(settings.get("newYearSize")));
            sizeScales.put(SeasonalOverlayView.SeasonMode.EASTER, parseSizeScale(settings.get("easterSize")));
            sizeScales.put(SeasonalOverlayView.SeasonMode.BIRTHDAY, parseSizeScale(settings.get("birthdaySize")));
        }
        recomputeSeasonAndSize();
    }

    private void loadModeSettings(Map<String, Object> settings, SeasonalOverlayView.SeasonMode mode, String prefix) {
        Object landing = settings.get(prefix + "LandingEnabled");
        if (landing instanceof Boolean) landingByMode.put(mode, (Boolean) landing);
        Object count = settings.get(prefix + "ParticleCount");
        if (count instanceof Number) particleCounts.put(mode, Math.max(10, Math.min(140, ((Number) count).intValue())));
        else if (count instanceof String) {
            try { particleCounts.put(mode, Math.max(10, Math.min(140, Integer.parseInt((String) count)))); }
            catch (NumberFormatException ignored) {}
        }
    }

    private float parseSizeScale(Object val) {
        if (val instanceof String) {
            String s = ((String) val).trim();
            if ("Small".equalsIgnoreCase(s)) return 0.72f;
            if ("Large".equalsIgnoreCase(s)) return 1.45f;
        }
        return 1.0f;
    }

    private void recomputeSeasonAndSize() {
        String choice = configuredSeason == null ? "Auto" : configuredSeason;
        SeasonalOverlayView.SeasonMode resolved;
        if ("Snow".equalsIgnoreCase(choice) || "Christmas".equalsIgnoreCase(choice)) {
            resolved = SeasonalOverlayView.SeasonMode.SNOW;
        } else if ("Leaves".equalsIgnoreCase(choice)) {
            resolved = SeasonalOverlayView.SeasonMode.LEAVES;
        } else if ("Halloween".equalsIgnoreCase(choice)) {
            resolved = SeasonalOverlayView.SeasonMode.HALLOWEEN;
        } else if ("Fireworks".equalsIgnoreCase(choice)) {
            resolved = SeasonalOverlayView.SeasonMode.FIREWORKS;
        } else if ("Easter".equalsIgnoreCase(choice)) {
            resolved = SeasonalOverlayView.SeasonMode.EASTER;
        } else if ("Birthday".equalsIgnoreCase(choice)) {
            resolved = SeasonalOverlayView.SeasonMode.BIRTHDAY;
        } else if ("Off".equalsIgnoreCase(choice)) {
            resolved = SeasonalOverlayView.SeasonMode.NONE;
        } else {
            resolved = resolveSeason(effectiveDate(), birthdayRaw);
        }
        activeSeason = resolved;
        Float scale = sizeScales.get(resolved);
        activeSizeScale = (scale == null) ? 1.0f : scale;
    }

    private LocalDate effectiveDate() {
        LocalDate today = LocalDate.now();
        if (!overrideDateEnabled || overrideDateRaw == null || overrideDateRaw.isEmpty()) {
            return today;
        }
        MonthDay parsedMd = parseMonthDay(overrideDateRaw);
        if (parsedMd != null) {
            return parsedMd.atYear(today.getYear());
        }
        try {
            return LocalDate.parse(overrideDateRaw);
        } catch (DateTimeParseException ignored) {
            return today;
        }
    }

    private MonthDay parseMonthDay(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.length() == 5 && trimmed.charAt(2) == '-') {
            try {
                return MonthDay.parse("--" + trimmed);
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
        return null;
    }

    static SeasonalOverlayView.SeasonMode resolveSeason(LocalDate date, String birthdayMmDd) {
        if (date == null) return SeasonalOverlayView.SeasonMode.NONE;
        MonthDay md = MonthDay.from(date);

        if (birthdayMmDd != null && birthdayMmDd.length() == 5 && birthdayMmDd.charAt(2) == '-') {
            try {
                MonthDay bday = MonthDay.parse("--" + birthdayMmDd);
                if (md.equals(bday)) {
                    return SeasonalOverlayView.SeasonMode.BIRTHDAY;
                }
            } catch (DateTimeParseException ignored) {}
        }

        if (md.compareTo(MonthDay.of(12, 30)) >= 0 || md.compareTo(MonthDay.of(1, 3)) <= 0) {
            return SeasonalOverlayView.SeasonMode.FIREWORKS;
        }
        if (md.getMonthValue() == 10) {
            return SeasonalOverlayView.SeasonMode.HALLOWEEN;
        }
        if (md.compareTo(MonthDay.of(9, 22)) >= 0 && md.compareTo(MonthDay.of(11, 20)) <= 0) {
            return SeasonalOverlayView.SeasonMode.LEAVES;
        }
        if (md.compareTo(MonthDay.of(12, 1)) >= 0 || md.compareTo(MonthDay.of(2, 29)) <= 0) {
            return SeasonalOverlayView.SeasonMode.SNOW;
        }
        return SeasonalOverlayView.SeasonMode.NONE;
    }

    private void pushStateToView() {
        SeasonalOverlayView view = activeView;
        SeasonalOverlayView.SeasonMode mode = activeSeason;
        float scale = activeSizeScale;
        float bScale = balloonSizeScale;
        boolean pile = Boolean.TRUE.equals(landingByMode.get(mode)) || landingPileEnabled;
        int count = particleCounts.containsKey(mode) ? particleCounts.get(mode) : 140;
        boolean topGather = balloonTopGatherEnabled;
        if (view != null) {
            view.post(() -> {
                view.setSeasonMode(mode);
                view.setSizeScale(scale);
                view.setBalloonSizeScale(bScale);
                view.setLandingPileEnabled(pile);
                view.setParticleCount(count);
                view.setBalloonTopGatherEnabled(topGather);
            });
        }
    }

    private void trySubscribe(String topic) {
        if (host == null) return;
        try {
            host.subscribe(topic);
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private void queryInitialState() {
        if (host == null) return;
        try {
            host.executeCommand("getScreensaverState", Collections.emptyMap(), (ok, data, error) -> {
                if (ok && data instanceof Map<?, ?>) {
                    screensaverActive = extractScreensaverActive((Map<?, ?>) data);
                    syncOverlayVisibility();
                }
            });
        } catch (RuntimeException | LinkageError ignored) {}
        try {
            host.executeCommand("getScreensaverAppearance", Collections.emptyMap(), (ok, data, error) -> {
                if (ok && data instanceof Map<?, ?>) {
                    applyAppearance((Map<?, ?>) data);
                }
            });
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private boolean extractScreensaverActive(Map<?, ?> map) {
        if (map == null) return false;
        Object active = map.get("active");
        if (active instanceof Boolean) return (Boolean) active;
        Object running = map.get("running");
        if (running instanceof Boolean) return (Boolean) running;
        Object state = map.get("state");
        if (state instanceof Boolean) return (Boolean) state;
        if (state != null) {
            String s = String.valueOf(state).toLowerCase();
            return "active".equals(s) || "running".equals(s) || "on".equals(s) || "true".equals(s);
        }
        Object view = map.get("view");
        return view != null && !"none".equalsIgnoreCase(String.valueOf(view)) && !"".equals(String.valueOf(view).trim());
    }

    private void applyAppearance(Map<?, ?> appearance) {
        if (appearance == null) return;
        boolean night = Boolean.TRUE.equals(appearance.get("night"));
        int color = Color.WHITE;
        Object textColor = appearance.get("textColor");
        if (night && textColor instanceof Number) color = ((Number) textColor).intValue();
        nightMode = night;
        nightTint = color;
        SeasonalOverlayView view = activeView;
        if (view != null) view.post(() -> view.setNightAppearance(nightMode, nightTint));
    }

    private synchronized void syncOverlayVisibility() {
        if (host == null) return;
        boolean shouldShow = screensaverActive && activeSeason != SeasonalOverlayView.SeasonMode.NONE;
        if (shouldShow) {
            if (!overlayShown) showOverlaySafely();
        } else if (overlayShown) {
            hideOverlaySafely();
        }
    }

    private void showOverlaySafely() {
        PluginHost currentHost = this.host;
        if (currentHost == null) return;
        try {
            currentHost.showOverlay(OVERLAY_KEY, buildSpec(), new OverlayFactory() {
                @Override
                public View create(Context context, KsTheme theme) {
                    SeasonalOverlayView view = new SeasonalOverlayView(context);
                    view.setSeasonMode(activeSeason);
                    view.setSizeScale(activeSizeScale);
                    view.setBalloonSizeScale(balloonSizeScale);
                    view.setLandingPileEnabled(Boolean.TRUE.equals(landingByMode.get(activeSeason)) || landingPileEnabled);
                    view.setParticleCount(particleCounts.get(activeSeason) == null ? 140 : particleCounts.get(activeSeason));
                    view.setBalloonTopGatherEnabled(balloonTopGatherEnabled);
                    view.setNightAppearance(nightMode, nightTint);
                    activeView = view;
                    return view;
                }

                @Override
                public void onThemeChanged(View view, KsTheme theme) {
                    if (view instanceof SeasonalOverlayView) {
                        SeasonalOverlayView sv = (SeasonalOverlayView) view;
                        sv.setSeasonMode(activeSeason);
                        sv.setSizeScale(activeSizeScale);
                        sv.setBalloonSizeScale(balloonSizeScale);
                        sv.setLandingPileEnabled(Boolean.TRUE.equals(landingByMode.get(activeSeason)) || landingPileEnabled);
                        sv.setParticleCount(particleCounts.get(activeSeason) == null ? 140 : particleCounts.get(activeSeason));
                        sv.setBalloonTopGatherEnabled(balloonTopGatherEnabled);
                        sv.setNightAppearance(nightMode, nightTint);
                    }
                }

                @Override
                public void onDestroy(View view) {
                    if (activeView == view) activeView = null;
                }
            });
            overlayShown = true;
        } catch (RuntimeException | LinkageError e) {
            if (currentHost != null) currentHost.log("Overlay unavailable: " + e.getMessage());
        }
    }

    private void hideOverlaySafely() {
        PluginHost currentHost = this.host;
        overlayShown = false;
        activeView = null;
        if (currentHost == null) return;
        try {
            currentHost.hideOverlay(OVERLAY_KEY);
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private OverlaySpec buildSpec() {
        OverlaySpec spec = OverlaySpec.fullScreen().touchable(false);
        try {
            return spec.layer(OverlaySpec.LAYER_TOP);
        } catch (LinkageError e) {
            try {
                return spec.onTop(true);
            } catch (LinkageError ignored) {
                return spec;
            }
        }
    }
}
