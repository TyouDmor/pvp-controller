package dev.pvpcontrols;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public record Output(boolean mouse, int code) {
    private static final Map<String, Integer> KEYS = createKeyTable();
    private static final Map<Integer, String> KEY_NAMES = invert(KEYS);
    private static final Map<String, Integer> BUTTONS = createButtonTable();
    private static final Map<Integer, String> BUTTON_NAMES = invert(BUTTONS);

    public static Output key(int code) { return new Output(false, code); }
    public static Output button(int code) { return new Output(true, code); }

    public static Output fromKeyCode(int code) {
        return KEY_NAMES.containsKey(code) ? key(code) : null;
    }

    public static Output fromMouseButton(int code) {
        return BUTTON_NAMES.containsKey(code) ? button(code) : null;
    }

    public String configName() {
        String name = (mouse ? BUTTON_NAMES : KEY_NAMES).get(code);
        if (name == null) throw new IllegalStateException("Unsupported output: " + this);
        return name;
    }

    static String configName(Output out) {
        return out == null ? "NONE" : out.configName();
    }

    static Output parse(String value) {
        String name = value.strip().toUpperCase(Locale.ROOT);
        if (name.equals("NONE")) return null;
        Integer keyCode = KEYS.get(name);
        if (keyCode != null) return key(keyCode);
        Integer buttonCode = BUTTONS.get(name);
        if (buttonCode != null) return button(buttonCode);
        throw new IllegalArgumentException("Unknown target: " + value);
    }

    private static Map<String, Integer> createKeyTable() {
        Map<String, Integer> m = new LinkedHashMap<>();
        // SDL3 USB HID scancodes (A..Z = 4..29, 1..9 = 30..38, 0 = 39, F1..F12 = 58..69).
        for (int i = 0; i < 26; i++) m.put(String.valueOf((char) ('A' + i)), InputConstants.KEY_A + i);
        m.put("0", InputConstants.KEY_0);
        for (int i = 1; i <= 9; i++) m.put(String.valueOf(i), InputConstants.KEY_1 + (i - 1));
        for (int i = 1; i <= 12; i++) m.put("F" + i, InputConstants.KEY_F1 + (i - 1));
        m.put("SPACE", InputConstants.KEY_SPACE);
        m.put("SHIFT", InputConstants.KEY_LSHIFT);
        m.put("RSHIFT", InputConstants.KEY_RSHIFT);
        m.put("CTRL", InputConstants.KEY_LCONTROL);
        m.put("RCTRL", InputConstants.KEY_RCONTROL);
        m.put("ALT", InputConstants.KEY_LALT);
        m.put("RALT", InputConstants.KEY_RALT);
        m.put("TAB", InputConstants.KEY_TAB);
        m.put("ESC", InputConstants.KEY_ESCAPE);
        m.put("ENTER", InputConstants.KEY_RETURN);
        m.put("BACKSPACE", InputConstants.KEY_BACKSPACE);
        m.put("CAPSLOCK", InputConstants.KEY_CAPSLOCK);
        m.put("UP", InputConstants.KEY_UP);
        m.put("DOWN", InputConstants.KEY_DOWN);
        m.put("LEFT", InputConstants.KEY_LEFT);
        m.put("RIGHT", InputConstants.KEY_RIGHT);
        m.put("INSERT", InputConstants.KEY_INSERT);
        m.put("DELETE", InputConstants.KEY_DELETE);
        m.put("HOME", InputConstants.KEY_HOME);
        m.put("END", InputConstants.KEY_END);
        m.put("PAGE_UP", InputConstants.KEY_PAGEUP);
        m.put("PAGE_DOWN", InputConstants.KEY_PAGEDOWN);
        m.put("MINUS", InputConstants.KEY_MINUS);
        m.put("EQUAL", InputConstants.KEY_EQUALS);
        m.put("COMMA", InputConstants.KEY_COMMA);
        m.put("PERIOD", InputConstants.KEY_PERIOD);
        m.put("SLASH", InputConstants.KEY_SLASH);
        m.put("SEMICOLON", InputConstants.KEY_SEMICOLON);
        m.put("APOSTROPHE", InputConstants.KEY_APOSTROPHE);
        m.put("LEFT_BRACKET", InputConstants.KEY_LBRACKET);
        m.put("RIGHT_BRACKET", InputConstants.KEY_RBRACKET);
        m.put("BACKSLASH", InputConstants.KEY_BACKSLASH);
        m.put("GRAVE", InputConstants.KEY_GRAVE);
        return m;
    }

    private static Map<String, Integer> createButtonTable() {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("MOUSE_LEFT", InputConstants.MOUSE_BUTTON_LEFT);
        m.put("MOUSE_RIGHT", InputConstants.MOUSE_BUTTON_RIGHT);
        m.put("MOUSE_MIDDLE", InputConstants.MOUSE_BUTTON_MIDDLE);
        m.put("MOUSE_4", InputConstants.MOUSE_BUTTON_4);
        m.put("MOUSE_5", InputConstants.MOUSE_BUTTON_5);
        return m;
    }

    private static Map<Integer, String> invert(Map<String, Integer> forward) {
        Map<Integer, String> inv = new LinkedHashMap<>();
        forward.forEach((k, v) -> inv.putIfAbsent(v, k));
        return inv;
    }
}
