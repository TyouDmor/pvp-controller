package dev.pvpcontrols;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

record Settings(double moveZone, double lookZone, double lookRate,
                ResponseCurve curvePreset, double lookCurve,
                double lookHorizontalScale, double lookVerticalScale,
                double menuCursorSpeed, double triggerPoint,
                boolean osInput, boolean antiDrift,
                Map<String, DriftProfile> driftProfiles,
                int slot, Output[] bindings) {
    // Order matches GLFW_GAMEPAD_BUTTON_* (0..14), then left and right triggers.
    static final String[] CONTROLS = {"a", "b", "x", "y", "lb", "rb", "back", "start", "guide",
            "ls", "rs", "up", "right", "down", "left", "lt", "rt"};
    static final String[] CONTROL_LABELS = {"A", "B", "X", "Y", "LB", "RB", "Back", "Start", "Guide",
            "LS (Click)", "RS (Click)", "D-Pad Up", "D-Pad Right", "D-Pad Down", "D-Pad Left", "LT", "RT"};
    private static final String[] DEFAULTS = {"SPACE", "SHIFT", "F", "E", "1", "2", "TAB",
            "ESC", "NONE", "CTRL", "MOUSE_MIDDLE", "3", "4", "5", "6", "MOUSE_RIGHT", "MOUSE_LEFT"};
    private static final String DRIFT_PREFIX = "drift.";

    static Settings defaults() {
        Output[] bindings = new Output[CONTROLS.length];
        for (int i = 0; i < bindings.length; i++) {
            bindings[i] = Output.parse(DEFAULTS[i]);
        }
        return new Settings(0.35, 0.16, 2000, ResponseCurve.RELAXED, 1.5,
                1.0, 1.0, 900, 0.55, true, false, Map.of(), -1, bindings);
    }

    DriftProfile driftProfile(String deviceId) {
        return deviceId == null ? null : driftProfiles.get(deviceId);
    }

    Settings withBinding(int control, Output output) {
        Output[] next = Arrays.copyOf(bindings, bindings.length);
        next[control] = output;
        return new Settings(moveZone, lookZone, lookRate, curvePreset, lookCurve,
                lookHorizontalScale, lookVerticalScale, menuCursorSpeed, triggerPoint,
                osInput, antiDrift, driftProfiles, slot, next);
    }

    Settings withCurve(ResponseCurve preset, double exponent) {
        return new Settings(moveZone, lookZone, lookRate, preset, exponent,
                lookHorizontalScale, lookVerticalScale, menuCursorSpeed, triggerPoint,
                osInput, antiDrift, driftProfiles, slot, Arrays.copyOf(bindings, bindings.length));
    }

    Settings withOsInput(boolean enabled) {
        return new Settings(moveZone, lookZone, lookRate, curvePreset, lookCurve,
                lookHorizontalScale, lookVerticalScale, menuCursorSpeed, triggerPoint,
                enabled, antiDrift, driftProfiles, slot, Arrays.copyOf(bindings, bindings.length));
    }

    Settings withAntiDrift(boolean enabled) {
        return new Settings(moveZone, lookZone, lookRate, curvePreset, lookCurve,
                lookHorizontalScale, lookVerticalScale, menuCursorSpeed, triggerPoint,
                osInput, enabled, driftProfiles, slot, Arrays.copyOf(bindings, bindings.length));
    }

    Settings withDrift(String deviceId, DriftProfile profile) {
        Map<String, DriftProfile> next = new LinkedHashMap<>(driftProfiles);
        next.put(deviceId, profile);
        return new Settings(moveZone, lookZone, lookRate, curvePreset, lookCurve,
                lookHorizontalScale, lookVerticalScale, menuCursorSpeed, triggerPoint,
                osInput, antiDrift, Map.copyOf(next), slot, Arrays.copyOf(bindings, bindings.length));
    }

    Settings withoutDrift(String deviceId) {
        Map<String, DriftProfile> next = new LinkedHashMap<>(driftProfiles);
        next.remove(deviceId);
        return new Settings(moveZone, lookZone, lookRate, curvePreset, lookCurve,
                lookHorizontalScale, lookVerticalScale, menuCursorSpeed, triggerPoint,
                osInput, antiDrift, Map.copyOf(next), slot, Arrays.copyOf(bindings, bindings.length));
    }

    Settings withTuning(double moveZone, double lookZone, double lookRate, double lookCurve,
                        double lookHorizontalScale, double lookVerticalScale,
                        double menuCursorSpeed, double triggerPoint) {
        ResponseCurve preset = Math.abs(lookCurve - this.lookCurve) > 1e-6
                ? ResponseCurve.matchExponent(lookCurve)
                : this.curvePreset;
        return new Settings(moveZone, lookZone, lookRate, preset, lookCurve,
                lookHorizontalScale, lookVerticalScale, menuCursorSpeed, triggerPoint,
                osInput, antiDrift, driftProfiles, slot, Arrays.copyOf(bindings, bindings.length));
    }

    Settings resetTuning() {
        Settings d = defaults();
        return new Settings(d.moveZone, d.lookZone, d.lookRate, d.curvePreset, d.lookCurve,
                d.lookHorizontalScale, d.lookVerticalScale, d.menuCursorSpeed, d.triggerPoint,
                osInput, antiDrift, driftProfiles, slot, Arrays.copyOf(bindings, bindings.length));
    }

    Settings resetBindings() {
        Settings d = defaults();
        return new Settings(moveZone, lookZone, lookRate, curvePreset, lookCurve,
                lookHorizontalScale, lookVerticalScale, menuCursorSpeed, triggerPoint,
                osInput, antiDrift, driftProfiles, slot, Arrays.copyOf(d.bindings, d.bindings.length));
    }

    static Settings load(Path file) throws IOException {
        Properties p = new Properties();
        p.setProperty("moveDeadzone", "0.35");
        p.setProperty("lookDeadzone", "0.16");
        p.setProperty("lookUnitsPerSecond", "2000");
        p.setProperty("lookCurve", "1.5");
        p.setProperty("lookHorizontalScale", "1.0");
        p.setProperty("lookVerticalScale", "1.0");
        p.setProperty("menuCursorSpeed", "900");
        p.setProperty("triggerThreshold", "0.55");
        p.setProperty("osInput", "true");
        p.setProperty("antiDrift", "false");
        p.setProperty("gamepadSlot", "auto");
        for (int i = 0; i < CONTROLS.length; i++) {
            p.setProperty("bind." + CONTROLS[i], DEFAULTS[i]);
        }
        if (Files.exists(file)) {
            try (var in = Files.newBufferedReader(file)) { p.load(in); }
        } else {
            Files.createDirectories(file.getParent());
            try (var out = Files.newBufferedWriter(file)) { p.store(out, "PVP Controller - Minecraft 1.21.11"); }
        }
        Output[] bindings = new Output[CONTROLS.length];
        for (int i = 0; i < bindings.length; i++) {
            bindings[i] = Output.parse(p.getProperty("bind." + CONTROLS[i]));
        }
        String slotText = p.getProperty("gamepadSlot").strip();
        int slot = slotText.equalsIgnoreCase("auto") ? -1 : Integer.parseInt(slotText) - 1;
        if (!slotText.equalsIgnoreCase("auto") && (slot < 0 || slot > 15)) {
            throw new IllegalArgumentException("gamepadSlot: auto, 1..16");
        }
        double curveExp = number(p, "lookCurve", 0.5, 4.0);
        String presetRaw = p.getProperty("curvePreset");
        ResponseCurve preset = presetRaw != null ? ResponseCurve.parse(presetRaw) : ResponseCurve.matchExponent(curveExp);
        Map<String, DriftProfile> drifts = new LinkedHashMap<>();
        for (String key : p.stringPropertyNames()) {
            if (!key.startsWith(DRIFT_PREFIX)) continue;
            DriftProfile profile = DriftProfile.parse(p.getProperty(key));
            if (profile != null) {
                drifts.put(key.substring(DRIFT_PREFIX.length()), profile);
            }
        }
        return new Settings(
                number(p, "moveDeadzone", 0.01, 0.95),
                number(p, "lookDeadzone", 0.0, 0.95),
                number(p, "lookUnitsPerSecond", 1, 100000),
                preset,
                curveExp,
                Math.min(number(p, "lookHorizontalScale", 0.0, 2.0), 1.0),
                Math.min(number(p, "lookVerticalScale", 0.0, 2.0), 1.0),
                number(p, "menuCursorSpeed", 50, 10000),
                number(p, "triggerThreshold", 0.05, 1),
                Boolean.parseBoolean(p.getProperty("osInput", "true").strip()),
                Boolean.parseBoolean(p.getProperty("antiDrift", "false").strip()),
                Map.copyOf(drifts),
                slot, bindings);
    }

    void save(Path file) throws IOException {
        Properties p = new Properties();
        p.setProperty("moveDeadzone", format(moveZone));
        p.setProperty("lookDeadzone", format(lookZone));
        p.setProperty("lookUnitsPerSecond", format(lookRate));
        p.setProperty("curvePreset", curvePreset.name());
        p.setProperty("lookCurve", format(lookCurve));
        p.setProperty("lookHorizontalScale", format(lookHorizontalScale));
        p.setProperty("lookVerticalScale", format(lookVerticalScale));
        p.setProperty("menuCursorSpeed", format(menuCursorSpeed));
        p.setProperty("triggerThreshold", format(triggerPoint));
        p.setProperty("osInput", String.valueOf(osInput));
        p.setProperty("antiDrift", String.valueOf(antiDrift));
        p.setProperty("gamepadSlot", slot < 0 ? "auto" : String.valueOf(slot + 1));
        for (int i = 0; i < CONTROLS.length; i++) {
            p.setProperty("bind." + CONTROLS[i], Output.configName(bindings[i]));
        }
        driftProfiles.forEach((id, profile) -> p.setProperty(DRIFT_PREFIX + id, profile.serialize()));
        Files.createDirectories(file.getParent());
        try (var out = Files.newBufferedWriter(file)) { p.store(out, "PVP Controller - Minecraft 1.21.11"); }
    }

    private static String format(double v) {
        return Math.rint(v) == v ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.2f", v);
    }

    private static double number(Properties p, String key, double min, double max) {
        double n = Double.parseDouble(p.getProperty(key));
        if (!(n >= min && n <= max)) {
            throw new IllegalArgumentException(key + ": " + min + ".." + max);
        }
        return n;
    }
}
