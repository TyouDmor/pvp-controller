package dev.pvpcontrols;

import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;
import static org.lwjgl.glfw.GLFW.*;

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
        for (char c = 'A'; c <= 'Z'; c++) m.put(String.valueOf(c), (int) c);
        for (char c = '0'; c <= '9'; c++) m.put(String.valueOf(c), (int) c);
        for (int i = 1; i <= 12; i++) m.put("F" + i, GLFW_KEY_F1 + (i - 1));
        m.put("SPACE", GLFW_KEY_SPACE);
        m.put("SHIFT", GLFW_KEY_LEFT_SHIFT);
        m.put("RSHIFT", GLFW_KEY_RIGHT_SHIFT);
        m.put("CTRL", GLFW_KEY_LEFT_CONTROL);
        m.put("RCTRL", GLFW_KEY_RIGHT_CONTROL);
        m.put("ALT", GLFW_KEY_LEFT_ALT);
        m.put("RALT", GLFW_KEY_RIGHT_ALT);
        m.put("TAB", GLFW_KEY_TAB);
        m.put("ESC", GLFW_KEY_ESCAPE);
        m.put("ENTER", GLFW_KEY_ENTER);
        m.put("BACKSPACE", GLFW_KEY_BACKSPACE);
        m.put("CAPSLOCK", GLFW_KEY_CAPS_LOCK);
        m.put("UP", GLFW_KEY_UP);
        m.put("DOWN", GLFW_KEY_DOWN);
        m.put("LEFT", GLFW_KEY_LEFT);
        m.put("RIGHT", GLFW_KEY_RIGHT);
        m.put("INSERT", GLFW_KEY_INSERT);
        m.put("DELETE", GLFW_KEY_DELETE);
        m.put("HOME", GLFW_KEY_HOME);
        m.put("END", GLFW_KEY_END);
        m.put("PAGE_UP", GLFW_KEY_PAGE_UP);
        m.put("PAGE_DOWN", GLFW_KEY_PAGE_DOWN);
        m.put("MINUS", GLFW_KEY_MINUS);
        m.put("EQUAL", GLFW_KEY_EQUAL);
        m.put("COMMA", GLFW_KEY_COMMA);
        m.put("PERIOD", GLFW_KEY_PERIOD);
        m.put("SLASH", GLFW_KEY_SLASH);
        m.put("SEMICOLON", GLFW_KEY_SEMICOLON);
        m.put("APOSTROPHE", GLFW_KEY_APOSTROPHE);
        m.put("LEFT_BRACKET", GLFW_KEY_LEFT_BRACKET);
        m.put("RIGHT_BRACKET", GLFW_KEY_RIGHT_BRACKET);
        m.put("BACKSLASH", GLFW_KEY_BACKSLASH);
        m.put("GRAVE", GLFW_KEY_GRAVE_ACCENT);
        return m;
    }

    private static Map<String, Integer> createButtonTable() {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("MOUSE_LEFT", GLFW_MOUSE_BUTTON_LEFT);
        m.put("MOUSE_RIGHT", GLFW_MOUSE_BUTTON_RIGHT);
        m.put("MOUSE_MIDDLE", GLFW_MOUSE_BUTTON_MIDDLE);
        m.put("MOUSE_4", GLFW_MOUSE_BUTTON_4);
        m.put("MOUSE_5", GLFW_MOUSE_BUTTON_5);
        return m;
    }

    private static Map<Integer, String> invert(Map<String, Integer> forward) {
        Map<Integer, String> inv = new LinkedHashMap<>();
        forward.forEach((k, v) -> inv.putIfAbsent(v, k));
        return inv;
    }
}
