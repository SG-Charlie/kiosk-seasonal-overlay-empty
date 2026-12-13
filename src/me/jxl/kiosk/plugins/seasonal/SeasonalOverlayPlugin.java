package me.jxl.kiosk.plugins.seasonal;

import android.content.Context;
import android.graphics.Color;
import android.view.View;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.MonthDay;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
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
    private final EnumMap<SeasonalOverlayView.SeasonMode, Boolean> landingByMode = new EnumMap<>(SeasonalOverlayView.SeasonMode.class);
    private final EnumMap<SeasonalOverlayView.SeasonMode, Integer> particleCounts = new EnumMap<>(SeasonalOverlayView.SeasonMode.class);
    private final EnumMap<SeasonalOverlayView.SeasonMode, Boolean> advancedEnabledByMode = new EnumMap<>(SeasonalOverlayView.SeasonMode.class);
    private final EnumMap<SeasonalOverlayView.SeasonMode, Float> spawnIntervals = new EnumMap<>(SeasonalOverlayView.SeasonMode.class);
    private final EnumMap<SeasonalOverlayView.SeasonMode, Float> fallSpeeds = new EnumMap<>(SeasonalOverlayView.SeasonMode.class);
    private final EnumMap<SeasonalOverlayView.SeasonMode, Float> driftSpeeds = new EnumMap<>(SeasonalOverlayView.SeasonMode.class);
    private final EnumMap<SeasonalOverlayView.SeasonMode, Float> particleLifetimes = new EnumMap<>(SeasonalOverlayView.SeasonMode.class);
    private volatile float snowPileAttraction = 1f;
    private volatile int halloweenPumpkins = 56, halloweenBats = 42, halloweenGhosts = 42;
    private volatile int birthdayBalloons = 35, birthdayConfetti = 105;
    private volatile float halloweenPumpkinScale = 1f, halloweenBatScale = 1f, halloweenGhostScale = 1f;
    private volatile float birthdayBalloonScale = 1f, birthdayConfettiScale = 1f;
    private volatile boolean balloonTopGatherEnabled = false;
    private volatile float balloonPopAfterSec = 45f;
    private volatile int fireworksQuality = 0;
    private volatile int snowStylePreset = 1;
    private volatile int snowQualityPreset = 0;
    private volatile int easterQualityPreset = 0;
    private volatile int leavesQualityPreset = 0;
    private volatile boolean leavesBoundaryInteraction = true;
    private volatile String calendarEntity = "";
    private volatile String subscribedCalendarEntity = "";
    private volatile SeasonalOverlayView.SeasonMode calendarSeason = SeasonalOverlayView.SeasonMode.NONE;
    private volatile List<?> autoDateRules = Collections.emptyList();

    private final EnumMap<SeasonalOverlayView.SeasonMode, Float> sizeScales =
        new EnumMap<>(SeasonalOverlayView.SeasonMode.class);

    private volatile SeasonalOverlayView.SeasonMode activeSeason = SeasonalOverlayView.SeasonMode.NONE;
    private volatile float activeSizeScale = 1.0f;
    private volatile SeasonalOverlayView activeView;

    public SeasonalOverlayPlugin() {
        for (SeasonalOverlayView.SeasonMode m : SeasonalOverlayView.SeasonMode.values()) {
            sizeScales.put(m, 1.0f);
            landingByMode.put(m, Boolean.FALSE);
            particleCounts.put(m, m == SeasonalOverlayView.SeasonMode.FIREWORKS ? 2000 : ((m == SeasonalOverlayView.SeasonMode.SNOW || m == SeasonalOverlayView.SeasonMode.LEAVES) ? 200 : 140));
            fallSpeeds.put(m, m == SeasonalOverlayView.SeasonMode.SNOW ? 2f : 1f);
            driftSpeeds.put(m, m == SeasonalOverlayView.SeasonMode.SNOW ? 0.7f : (m == SeasonalOverlayView.SeasonMode.LEAVES ? 1.75f : 1f));
            particleLifetimes.put(m, m == SeasonalOverlayView.SeasonMode.SNOW ? 0.9f : (m == SeasonalOverlayView.SeasonMode.LEAVES ? 0.5f : 1f));
            advancedEnabledByMode.put(m, Boolean.FALSE);
            spawnIntervals.put(m, 1f);
        }
    }

    @Override
    public synchronized void start(PluginHost host, Map<String, Object> settings) {
        this.host = host;
        applySettings(settings);
        trySubscribe("screensaver.state");
        trySubscribe("screensaver.appearance");
        configureCalendarSubscription();
        publishEffectSelect();
        queryInitialState();
        host.log("SeasonalOverlayPlugin started (" + activeSeason + ")");
    }

    @Override
    public synchronized void configure(Map<String, Object> settings) {
        applySettings(settings);
        configureCalendarSubscription();
        publishEffectSelect();
        pushStateToView();
        syncOverlayVisibility();
    }

    @Override
    public void execute(String command, Map<String, Object> arguments) {
        throw new IllegalArgumentException("Unknown command: " + command);
    }

    @Override
    public void onEvent(String event, Map<String, Object> payload) {
        if ("select.seasonal_effect".equals(event)) {
            Object option = payload == null ? null : payload.get("option");
            if (option instanceof String && isValidSeasonChoice((String) option)) {
                configuredSeason = (String) option;
                Map<String, Object> changed = new LinkedHashMap<>();
                changed.put("seasonMode", configuredSeason);
                try { if (host != null) host.updateSettings(changed); } catch (RuntimeException | LinkageError ignored) {}
                recomputeSeasonAndSize();
                if ("Calendar".equalsIgnoreCase(configuredSeason)) queryCalendarEvents();
                publishEffectSelect();
                pushStateToView();
                syncOverlayVisibility();
            }
            return;
        }
        if (calendarEntity != null && !calendarEntity.isEmpty()
                && ("ks.ha.entity." + calendarEntity).equals(event)
                && "Calendar".equalsIgnoreCase(configuredSeason)) queryCalendarEvents();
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
        try { if (host != null) host.removeSelect("seasonal_effect"); } catch (RuntimeException | LinkageError ignored) {}
        host = null;
    }

    private void applySettings(Map<String, Object> settings) {
        if (settings != null) {
            Object mode = settings.get("seasonMode");
            if (mode instanceof String) configuredSeason = (String) mode;
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.SNOW, "snow");
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.LEAVES, "leaves");
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.HALLOWEEN, "halloween");
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.FIREWORKS, "newYear");
            loadModeSettings(settings, SeasonalOverlayView.SeasonMode.EASTER, "easter");
            loadMotionSettings(settings, SeasonalOverlayView.SeasonMode.SNOW, "snow");
            loadMotionSettings(settings, SeasonalOverlayView.SeasonMode.LEAVES, "leaves");
            loadMotionSettings(settings, SeasonalOverlayView.SeasonMode.HALLOWEEN, "halloween");
            loadMotionSettings(settings, SeasonalOverlayView.SeasonMode.EASTER, "easter");
            loadMotionSettings(settings, SeasonalOverlayView.SeasonMode.FIREWORKS, "fireworks");
            Object birthdayQuality = settings.get("birthdayQualityPreset");
            int birthdayQualityLevel = birthdayQuality instanceof String && "Medium".equals(birthdayQuality) ? 1
                : (birthdayQuality instanceof String && "Low".equals(birthdayQuality) ? 2 : 0);
            birthdayBalloons = birthdayQualityLevel == 0 ? 50 : (birthdayQualityLevel == 1 ? 35 : 20);
            birthdayConfetti = birthdayQualityLevel == 0 ? 150 : (birthdayQualityLevel == 1 ? 100 : 50);
            fallSpeeds.put(SeasonalOverlayView.SeasonMode.BIRTHDAY, 1.8f);
            driftSpeeds.put(SeasonalOverlayView.SeasonMode.BIRTHDAY, 0.35f);
            spawnIntervals.put(SeasonalOverlayView.SeasonMode.BIRTHDAY, 1f);
            particleLifetimes.put(SeasonalOverlayView.SeasonMode.BIRTHDAY, 1f);
            advancedEnabledByMode.put(SeasonalOverlayView.SeasonMode.BIRTHDAY, Boolean.FALSE);
            snowPileAttraction = 0.05f;
            Object leafQuality = settings.get("leavesQualityPreset");
            leavesQualityPreset = leafQuality instanceof String && "Medium".equals(leafQuality) ? 1
                : (leafQuality instanceof String && "Low".equals(leafQuality) ? 2 : 0);
            leavesBoundaryInteraction = !Boolean.FALSE.equals(settings.get("leavesBoundaryInteraction"));
            particleCounts.put(SeasonalOverlayView.SeasonMode.LEAVES,
                leavesQualityPreset == 1 ? 150 : (leavesQualityPreset == 2 ? 100 : 200));
            particleLifetimes.put(SeasonalOverlayView.SeasonMode.LEAVES,
                leavesQualityPreset == 1 ? 2f : (leavesQualityPreset == 2 ? 1f : 3f));
            fallSpeeds.put(SeasonalOverlayView.SeasonMode.LEAVES, 1f);
            driftSpeeds.put(SeasonalOverlayView.SeasonMode.LEAVES, 1f);
            spawnIntervals.put(SeasonalOverlayView.SeasonMode.LEAVES, 1f);
            halloweenPumpkins = readInt(settings, "halloweenPumpkins", 56, 0, 400);
            halloweenBats = readInt(settings, "halloweenBats", 42, 0, 400);
            halloweenGhosts = readInt(settings, "halloweenGhosts", 42, 0, 400);
            halloweenPumpkinScale = readFloat(settings, "halloweenPumpkinSize", 1f, 0.5f, 2f);
            halloweenBatScale = readFloat(settings, "halloweenBatSize", 1f, 0.5f, 2f);
            halloweenGhostScale = readFloat(settings, "halloweenGhostSize", 1f, 0.5f, 2f);
            birthdayBalloonScale = readFloat(settings, "birthdayBalloonSize", 1f, 0.5f, 2f);
            birthdayConfettiScale = readFloat(settings, "birthdayConfettiSize", 1f, 0.5f, 2f);
            balloonTopGatherEnabled = !Boolean.FALSE.equals(settings.get("balloonTopGatherEnabled"));
            Object quality = settings.get("newYearQualityPreset");
            if (quality instanceof String) fireworksQuality = "Medium".equals(quality) ? 1 : ("Low".equals(quality) ? 2 : 0);
            snowStylePreset = 1; // Crosswind is the fixed Snow baseline.
            Object snowQuality = settings.get("snowQualityPreset");
            snowQualityPreset = snowQuality instanceof String && "Medium".equals(snowQuality) ? 1 : (snowQuality instanceof String && "Low".equals(snowQuality) ? 2 : 0);
            particleLifetimes.put(SeasonalOverlayView.SeasonMode.SNOW, 0.9f);
            Object rules = settings.get("autoDateRules");
            autoDateRules = rules instanceof List ? (List<?>) rules : Collections.emptyList();
            Object calendar = settings.get("calendarEntity");
            calendarEntity = calendar instanceof String ? ((String) calendar).trim() : "";

            Object easterQuality = settings.get("easterQualityPreset");
            easterQualityPreset = easterQuality instanceof String && "Medium".equals(easterQuality) ? 1
                : (easterQuality instanceof String && "Low".equals(easterQuality) ? 2 : 0);
            // Easter eggs do not gather on the ground.
            landingByMode.put(SeasonalOverlayView.SeasonMode.EASTER, Boolean.FALSE);
            particleCounts.put(SeasonalOverlayView.SeasonMode.EASTER,
                easterQualityPreset == 0 ? 200 : (easterQualityPreset == 1 ? 140 : 80));
            sizeScales.put(SeasonalOverlayView.SeasonMode.SNOW, readFloat(settings, "snowSizeScale", 0.5f, 0.25f, 1.5f));
            sizeScales.put(SeasonalOverlayView.SeasonMode.LEAVES, parseSizeScale(settings.get("leavesSizeScale")));
            sizeScales.put(SeasonalOverlayView.SeasonMode.HALLOWEEN, parseSizeScale(settings.get("halloweenSizeScale")));
            sizeScales.put(SeasonalOverlayView.SeasonMode.FIREWORKS, 0.5f);
            sizeScales.put(SeasonalOverlayView.SeasonMode.EASTER, parseSizeScale(settings.get("easterSizeScale")));
            sizeScales.put(SeasonalOverlayView.SeasonMode.BIRTHDAY, 1.0f);
        }
        recomputeSeasonAndSize();
    }

    private static final String[] EFFECT_OPTIONS = {
        "Auto", "Calendar", "Birthday", "Easter", "Fireworks", "Halloween", "Leaves", "Snow", "Off"
    };

    private boolean isValidSeasonChoice(String choice) {
        for (String option : EFFECT_OPTIONS) if (option.equals(choice)) return true;
        return false;
    }

    private void publishEffectSelect() {
        PluginHost current = host;
        if (current == null) return;
        try { current.publishSelect("seasonal_effect", "Seasonal effect", EFFECT_OPTIONS, configuredSeason); }
        catch (RuntimeException | LinkageError ignored) {}
    }

    private void configureCalendarSubscription() {
        PluginHost current = host;
        if (current == null) return;
        String nextEntity = calendarEntity == null ? "" : calendarEntity;
        if (!subscribedCalendarEntity.equals(nextEntity)) {
            if (!subscribedCalendarEntity.isEmpty()) {
                try { current.unsubscribe("ha.entity." + subscribedCalendarEntity); }
                catch (RuntimeException | LinkageError ignored) {}
            }
            subscribedCalendarEntity = nextEntity;
            if (!nextEntity.isEmpty()) {
                try { current.subscribe("ha.entity." + nextEntity); }
                catch (RuntimeException | LinkageError ignored) {}
            }
        }
        if ("Calendar".equalsIgnoreCase(configuredSeason)) queryCalendarEvents();
    }

    private void queryCalendarEvents() {
        PluginHost current = host;
        final String entity = calendarEntity;
        if (current == null || entity == null || entity.isEmpty()
                || !"Calendar".equalsIgnoreCase(configuredSeason)) {
            calendarSeason = SeasonalOverlayView.SeasonMode.NONE;
            recomputeSeasonAndSize();
            pushStateToView();
            syncOverlayVisibility();
            return;
        }
        LocalDate today = LocalDate.now();
        Map<String, Object> serviceData = new LinkedHashMap<>();
        serviceData.put("start_date_time", today.toString() + "T00:00:00");
        serviceData.put("end_date_time", today.plusDays(1).toString() + "T00:00:00");
        Map<String, Object> target = new LinkedHashMap<>();
        target.put("entity_id", entity);
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("type", "call_service");
        message.put("domain", "calendar");
        message.put("service", "get_events");
        message.put("service_data", serviceData);
        message.put("target", target);
        message.put("return_response", true);
        try {
            current.haCall(message, (ok, data, error) -> {
                if (host != current || !entity.equals(calendarEntity)
                        || !"Calendar".equalsIgnoreCase(configuredSeason)) return;
                calendarSeason = ok ? findCalendarSeason(data, entity) : SeasonalOverlayView.SeasonMode.NONE;
                recomputeSeasonAndSize();
                pushStateToView();
                syncOverlayVisibility();
            });
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private SeasonalOverlayView.SeasonMode findCalendarSeason(Object result, String entity) {
        Map<?, ?> root = asMap(result);
        Object response = root.get("response");
        if (response instanceof Map) root = asMap(response);
        Map<?, ?> calendar = asMap(root.get(entity));
        Object eventsObject = calendar.get("events");
        if (!(eventsObject instanceof List)) return SeasonalOverlayView.SeasonMode.NONE;
        SeasonalOverlayView.SeasonMode[] priority = {
            SeasonalOverlayView.SeasonMode.BIRTHDAY, SeasonalOverlayView.SeasonMode.EASTER,
            SeasonalOverlayView.SeasonMode.FIREWORKS, SeasonalOverlayView.SeasonMode.HALLOWEEN,
            SeasonalOverlayView.SeasonMode.LEAVES, SeasonalOverlayView.SeasonMode.SNOW
        };
        for (SeasonalOverlayView.SeasonMode candidate : priority) {
            String name = displayName(candidate);
            Pattern pattern = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])" + Pattern.quote(name) + "(?![\\p{L}\\p{N}])");
            for (Object item : (List<?>) eventsObject) {
                Object summary = asMap(item).get("summary");
                if (summary != null && pattern.matcher(String.valueOf(summary)).find()) return candidate;
            }
        }
        return SeasonalOverlayView.SeasonMode.NONE;
    }

    private static String displayName(SeasonalOverlayView.SeasonMode mode) {
        switch (mode) {
            case BIRTHDAY: return "Birthday";
            case EASTER: return "Easter";
            case FIREWORKS: return "Fireworks";
            case HALLOWEEN: return "Halloween";
            case LEAVES: return "Leaves";
            case SNOW: return "Snow";
            default: return "";
        }
    }

    private static Map<?, ?> asMap(Object value) {
        return value instanceof Map ? (Map<?, ?>) value : Collections.emptyMap();
    }

    private void loadMotionSettings(Map<String, Object> settings, SeasonalOverlayView.SeasonMode mode, String prefix) {
        Object raw = settings.get(prefix + "AdvancedControls");
        Map<?, ?> controls = Collections.emptyMap();
        if (raw instanceof List && !((List<?>) raw).isEmpty()) controls = asMap(((List<?>) raw).get(0));
        advancedEnabledByMode.put(mode, Boolean.TRUE.equals(controls.get("enabled")));
        fallSpeeds.put(mode, readFloatValue(controls.get("fallSpeed"), fallSpeeds.get(mode), 0.1f, 4f));
        driftSpeeds.put(mode, readFloatValue(controls.get("driftSpeed"), driftSpeeds.get(mode), 0.1f, 4f));
        spawnIntervals.put(mode, readFloatValue(controls.get("spawnInterval"), 1f, 0.25f, 3f));
        particleLifetimes.put(mode, mode == SeasonalOverlayView.SeasonMode.SNOW ? 0.9f : readFloat(settings, prefix + "ParticleLifetime", particleLifetimes.get(mode), 0.05f, 3f));
    }

    private void loadModeSettings(Map<String, Object> settings, SeasonalOverlayView.SeasonMode mode, String prefix) {
        Object landing = settings.get(prefix + "LandingEnabled");
        if (landing instanceof Boolean) landingByMode.put(mode, (Boolean) landing);
        Object count = settings.get(prefix + "ParticleCount");
        int maximumCount = mode == SeasonalOverlayView.SeasonMode.FIREWORKS ? 2000 : (mode == SeasonalOverlayView.SeasonMode.SNOW ? 1000 : 400);
        if (count instanceof Number) particleCounts.put(mode, Math.max(10, Math.min(maximumCount, ((Number) count).intValue())));
        else if (count instanceof String) {
            try { particleCounts.put(mode, Math.max(10, Math.min(maximumCount, Integer.parseInt((String) count)))); }
            catch (NumberFormatException ignored) {}
        }
    }

    private static int readInt(Map<String, Object> settings, String key, int fallback, int min, int max) {
        Object value = settings.get(key);
        return value instanceof Number ? Math.max(min, Math.min(max, ((Number) value).intValue())) : fallback;
    }
    private static float readFloat(Map<String, Object> settings, String key, float fallback, float min, float max) {
        return readFloatValue(settings.get(key), fallback, min, max);
    }
    private static float readFloatValue(Object value, float fallback, float min, float max) {
        return value instanceof Number ? Math.max(min, Math.min(max, ((Number) value).floatValue())) : fallback;
    }

    private float parseSizeScale(Object val) {
        if (val instanceof Number) return Math.max(0.5f, Math.min(5f, ((Number) val).floatValue()));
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
        } else if ("Calendar".equalsIgnoreCase(choice)) {
            resolved = calendarSeason;
        } else {
            resolved = resolveAutoSeason(LocalDate.now(), autoDateRules);
        }
        activeSeason = resolved;
        Float scale = sizeScales.get(resolved);
        activeSizeScale = (scale == null) ? 1.0f : scale;
    }

    static SeasonalOverlayView.SeasonMode resolveSeason(LocalDate date) {
        return resolveAutoSeason(date, Collections.emptyList());
    }

    static SeasonalOverlayView.SeasonMode resolveAutoSeason(LocalDate date, List<?> rules) {
        return resolveAutoSeason(date, LocalTime.now(), rules);
    }

    static SeasonalOverlayView.SeasonMode resolveAutoSeason(LocalDate date, LocalTime time, List<?> rules) {
        if (date == null || rules == null) return SeasonalOverlayView.SeasonMode.NONE;
        LocalTime now = time == null ? LocalTime.MIDNIGHT : time;
        for (Object item : rules) {
            Map<?, ?> rule = asMap(item);
            String overlay = String.valueOf(rule.get("overlay"));
            SeasonalOverlayView.SeasonMode candidate = modeFromName(overlay);
            if (candidate == SeasonalOverlayView.SeasonMode.NONE) continue;
            boolean matches = false;
            boolean special = "Easter".equalsIgnoreCase(overlay) || "Snow".equalsIgnoreCase(overlay);
            String periodType = special ? String.valueOf(rule.get("specialRuleType")) : "Date range";
            // Preserve saved date rules created by older versions of the plugin.
            String legacyType = "Easter".equalsIgnoreCase(overlay)
                ? String.valueOf(rule.get("easterRuleType"))
                : ("Snow".equalsIgnoreCase(overlay) ? String.valueOf(rule.get("snowRuleType")) : "");
            if (("null".equalsIgnoreCase(legacyType) || legacyType.isEmpty()) && special) {
                legacyType = String.valueOf(rule.get("ruleType"));
            }
            if (("null".equalsIgnoreCase(periodType) || periodType.isEmpty()
                    || ("Date range".equalsIgnoreCase(periodType) && !legacyType.isEmpty()
                        && !"null".equalsIgnoreCase(legacyType)
                        && parseMonthDay(rule.get("specialStartDate")) == null
                        && parseMonthDay(rule.get("startDate")) == null))
                    && !"null".equalsIgnoreCase(legacyType) && !legacyType.isEmpty()) {
                periodType = legacyType;
            }
            if ("Easter period".equalsIgnoreCase(periodType) && "Easter".equalsIgnoreCase(overlay)) {
                LocalDate easter = westernEaster(date.getYear());
                int before = Math.max(0, Math.min(60, number(rule.get("daysBefore"), 7)));
                int after = Math.max(0, Math.min(60, number(rule.get("daysAfter"), 1)));
                matches = !date.isBefore(easter.minusDays(before)) && !date.isAfter(easter.plusDays(after));
            } else if ("Christmas period".equalsIgnoreCase(periodType) && "Snow".equalsIgnoreCase(overlay)) {
                LocalDate christmas = LocalDate.of(date.getYear(), 12, 25);
                int before = Math.max(0, Math.min(60, number(rule.get("christmasDaysBefore"), number(rule.get("daysBefore"), 0))));
                int after = Math.max(0, Math.min(60, number(rule.get("christmasDaysAfter"), number(rule.get("daysAfter"), 0))));
                matches = !date.isBefore(christmas.minusDays(before)) && !date.isAfter(christmas.plusDays(after));
            } else {
                MonthDay from = parseMonthDay(rule.get(special ? "specialStartDate" : "startDate"));
                MonthDay to = parseMonthDay(rule.get(special ? "specialEndDate" : "endDate"));
                if (special && from == null) from = parseMonthDay(rule.get("startDate"));
                if (special && to == null) to = parseMonthDay(rule.get("endDate"));
                if (from != null && to != null) {
                    MonthDay today = MonthDay.from(date);
                    boolean inDateRange = from.compareTo(to) <= 0
                        ? today.compareTo(from) >= 0 && today.compareTo(to) <= 0
                        : today.compareTo(from) >= 0 || today.compareTo(to) <= 0;
                    if (inDateRange) {
                        String startKey = special ? "specialStartTime" : "startTime";
                        String stopKey = special ? "specialEndTime" : "endTime";
                        LocalTime startTime = parseTime(rule.get(startKey), LocalTime.MIDNIGHT);
                        LocalTime stopTime = parseTime(rule.get(stopKey), LocalTime.of(23, 59, 59));
                        if (from.equals(to) && startTime.isAfter(stopTime)) {
                            matches = !now.isBefore(startTime) || !now.isAfter(stopTime);
                        } else {
                            matches = (!today.equals(from) || !now.isBefore(startTime))
                                && (!today.equals(to) || !now.isAfter(stopTime));
                        }
                    }
                }
            }
            if (matches) return candidate;
        }
        return SeasonalOverlayView.SeasonMode.NONE;
    }

    private static LocalTime parseTime(Object value, LocalTime fallback) {
        if (value == null) return fallback;
        try { return LocalTime.parse(String.valueOf(value).trim()); }
        catch (RuntimeException ignored) { return fallback; }
    }

    private static int number(Object value, int fallback) {
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    private static MonthDay parseMonthDay(Object value) {
        if (value == null) return null;
        try { return MonthDay.parse("--" + String.valueOf(value).trim()); }
        catch (RuntimeException ignored) { return null; }
    }

    private static SeasonalOverlayView.SeasonMode modeFromName(String name) {
        if ("Birthday".equalsIgnoreCase(name)) return SeasonalOverlayView.SeasonMode.BIRTHDAY;
        if ("Easter".equalsIgnoreCase(name)) return SeasonalOverlayView.SeasonMode.EASTER;
        if ("Fireworks".equalsIgnoreCase(name)) return SeasonalOverlayView.SeasonMode.FIREWORKS;
        if ("Halloween".equalsIgnoreCase(name)) return SeasonalOverlayView.SeasonMode.HALLOWEEN;
        if ("Leaves".equalsIgnoreCase(name)) return SeasonalOverlayView.SeasonMode.LEAVES;
        if ("Snow".equalsIgnoreCase(name)) return SeasonalOverlayView.SeasonMode.SNOW;
        return SeasonalOverlayView.SeasonMode.NONE;
    }

    private static LocalDate westernEaster(int year) {
        int a = year % 19, b = year / 100, c = year % 100;
        int d = b / 4, e = b % 4, f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4, k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int mm = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * mm + 114) / 31;
        int day = ((h + l - 7 * mm + 114) % 31) + 1;
        return LocalDate.of(year, month, day);
    }

    private int particleCountFor(SeasonalOverlayView.SeasonMode mode) {
        if (mode == SeasonalOverlayView.SeasonMode.FIREWORKS) {
            int selectedCount = Math.min(2000, particleCounts.getOrDefault(mode, 2000));
            float presetScale = fireworksQuality == 1 ? 0.60f : (fireworksQuality == 2 ? 0.30f : 1f);
            return Math.max(10, Math.round(selectedCount * presetScale));
        }
        if (mode == SeasonalOverlayView.SeasonMode.SNOW) return snowQualityPreset == 1 ? 300 : (snowQualityPreset == 2 ? 150 : 500);
        if (mode == SeasonalOverlayView.SeasonMode.HALLOWEEN) return Math.min(400, halloweenPumpkins + halloweenBats + halloweenGhosts);
        if (mode == SeasonalOverlayView.SeasonMode.BIRTHDAY) return Math.min(400, birthdayBalloons + birthdayConfetti);
        if (mode == SeasonalOverlayView.SeasonMode.EASTER) return easterQualityPreset == 0 ? 200 : (easterQualityPreset == 1 ? 140 : 80);
        Integer count = particleCounts.get(mode);
        return count == null ? 140 : count;
    }

    private void pushStateToView() {
        SeasonalOverlayView view = activeView;
        SeasonalOverlayView.SeasonMode mode = activeSeason;
        float scale = activeSizeScale;
        boolean pile = mode == SeasonalOverlayView.SeasonMode.LEAVES || (mode != SeasonalOverlayView.SeasonMode.BIRTHDAY && mode != SeasonalOverlayView.SeasonMode.EASTER && Boolean.TRUE.equals(landingByMode.get(mode)));
        int count = particleCountFor(mode);
        boolean topGather = balloonTopGatherEnabled;
        int pumpkins = Math.min(400, halloweenPumpkins);
        int bats = Math.min(halloweenBats, 400 - pumpkins);
        int ghosts = Math.min(halloweenGhosts, 400 - pumpkins - bats);
        int balloons = Math.min(400, birthdayBalloons);
        int confetti = Math.min(birthdayConfetti, 400 - balloons);
        float ps = halloweenPumpkinScale, bs = halloweenBatScale, gs = halloweenGhostScale;
        float bals = birthdayBalloonScale, cs = birthdayConfettiScale;
        float fall = fallSpeeds.getOrDefault(mode, 1f);
        float drift = driftSpeeds.getOrDefault(mode, 1f);
        float spawn = (mode == SeasonalOverlayView.SeasonMode.LEAVES || Boolean.TRUE.equals(advancedEnabledByMode.get(mode))) ? spawnIntervals.getOrDefault(mode, 1f) : 1f;
        float life = particleLifetimes.getOrDefault(mode, 1f);
        float pileAttraction = snowPileAttraction;
        int selectedSnowStyle = snowStylePreset;
        int selectedEasterQuality = easterQualityPreset;
        if (view != null) {
            view.post(() -> {
                view.setSeasonMode(mode);
                view.setSizeScale(scale);
                view.setLandingPileEnabled(pile);
                view.setPileAttraction(pileAttraction);
                if (mode == SeasonalOverlayView.SeasonMode.LEAVES) {
                    view.setLeavesPhysics();
                    view.setLeafBoundaryInteraction(leavesBoundaryInteraction);
                }
                if (mode == SeasonalOverlayView.SeasonMode.SNOW) view.setSnowStylePreset(selectedSnowStyle);
                if (mode == SeasonalOverlayView.SeasonMode.EASTER) view.setEasterQualityPreset(selectedEasterQuality);
                view.setParticleCount(count);
                if (mode == SeasonalOverlayView.SeasonMode.FIREWORKS) { view.setSparkCount(count); view.setFireworksQuality(fireworksQuality); }
                view.setBalloonTopGatherEnabled(topGather);
                view.setBalloonPopAfterSec(balloonPopAfterSec);
                view.setHalloweenMix(pumpkins, bats, ghosts);
                view.setBirthdayMix(balloons, confetti);
                view.setTypeSizes(ps, bs, gs, bals, cs);
                view.setAdvancedMotion(fall, drift, spawn, life);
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
                    view.setLandingPileEnabled(activeSeason == SeasonalOverlayView.SeasonMode.LEAVES || (activeSeason != SeasonalOverlayView.SeasonMode.BIRTHDAY && activeSeason != SeasonalOverlayView.SeasonMode.EASTER && Boolean.TRUE.equals(landingByMode.get(activeSeason))));
                    view.setPileAttraction(snowPileAttraction);
                    if (activeSeason == SeasonalOverlayView.SeasonMode.LEAVES) {
                        view.setLeavesPhysics();
                        view.setLeafBoundaryInteraction(leavesBoundaryInteraction);
                    }
                    if (activeSeason == SeasonalOverlayView.SeasonMode.SNOW) view.setSnowStylePreset(snowStylePreset);
                    view.setParticleCount(particleCountFor(activeSeason));
                    if (activeSeason == SeasonalOverlayView.SeasonMode.FIREWORKS) { view.setSparkCount(particleCountFor(activeSeason)); view.setFireworksQuality(fireworksQuality); }
                    view.setBalloonTopGatherEnabled(balloonTopGatherEnabled);
                    view.setBalloonPopAfterSec(balloonPopAfterSec);
                    view.setHalloweenMix(halloweenPumpkins, halloweenBats, halloweenGhosts);
                    view.setBirthdayMix(birthdayBalloons, birthdayConfetti);
                    view.setTypeSizes(halloweenPumpkinScale, halloweenBatScale, halloweenGhostScale, birthdayBalloonScale, birthdayConfettiScale);
                    view.setAdvancedMotion(fallSpeeds.getOrDefault(activeSeason, 1f), driftSpeeds.getOrDefault(activeSeason, 1f), (activeSeason == SeasonalOverlayView.SeasonMode.LEAVES || Boolean.TRUE.equals(advancedEnabledByMode.get(activeSeason))) ? spawnIntervals.getOrDefault(activeSeason, 1f) : 1f, particleLifetimes.getOrDefault(activeSeason, 1f));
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
                        sv.setLandingPileEnabled(activeSeason == SeasonalOverlayView.SeasonMode.LEAVES || (activeSeason != SeasonalOverlayView.SeasonMode.BIRTHDAY && activeSeason != SeasonalOverlayView.SeasonMode.EASTER && Boolean.TRUE.equals(landingByMode.get(activeSeason))));
                        sv.setPileAttraction(snowPileAttraction);
                        if (activeSeason == SeasonalOverlayView.SeasonMode.LEAVES) {
                            sv.setLeavesPhysics();
                            sv.setLeafBoundaryInteraction(leavesBoundaryInteraction);
                        }
                        if (activeSeason == SeasonalOverlayView.SeasonMode.SNOW) sv.setSnowStylePreset(snowStylePreset);
                        sv.setParticleCount(particleCountFor(activeSeason));
                        if (activeSeason == SeasonalOverlayView.SeasonMode.FIREWORKS) { sv.setSparkCount(particleCountFor(activeSeason)); sv.setFireworksQuality(fireworksQuality); }
                        sv.setBalloonTopGatherEnabled(balloonTopGatherEnabled);
                        sv.setBalloonPopAfterSec(balloonPopAfterSec);
                        sv.setHalloweenMix(halloweenPumpkins, halloweenBats, halloweenGhosts);
                        sv.setBirthdayMix(birthdayBalloons, birthdayConfetti);
                        sv.setTypeSizes(halloweenPumpkinScale, halloweenBatScale, halloweenGhostScale, birthdayBalloonScale, birthdayConfettiScale);
                        sv.setAdvancedMotion(fallSpeeds.getOrDefault(activeSeason, 1f), driftSpeeds.getOrDefault(activeSeason, 1f), (activeSeason == SeasonalOverlayView.SeasonMode.LEAVES || Boolean.TRUE.equals(advancedEnabledByMode.get(activeSeason))) ? spawnIntervals.getOrDefault(activeSeason, 1f) : 1f, particleLifetimes.getOrDefault(activeSeason, 1f));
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
