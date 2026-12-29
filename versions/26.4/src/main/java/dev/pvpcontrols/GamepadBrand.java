package dev.pvpcontrols;

import java.util.Locale;

final class GamepadBrand {
    private static final String[] XBOX_LABELS = {
            "A", "B", "X", "Y", "LB", "RB", "View", "Menu", "Xbox",
            "LS", "RS", "D-Pad Up", "D-Pad Right", "D-Pad Down", "D-Pad Left", "LT", "RT"
    };
    private static final String[] PS_LABELS = {
            "Cross", "Circle", "Square", "Triangle", "L1", "R1", "Create", "Options", "PS",
            "L3", "R3", "D-Pad Up", "D-Pad Right", "D-Pad Down", "D-Pad Left", "L2", "R2"
    };
    private static final String[] SWITCH_LABELS = {
            "B", "A", "Y", "X", "L", "R", "Minus", "Plus", "Home",
            "L Stick", "R Stick", "D-Pad Up", "D-Pad Right", "D-Pad Down", "D-Pad Left", "ZL", "ZR"
    };

    private GamepadBrand() {}

    static String displayName(String raw) {
        if (raw == null || raw.isBlank()) return "Controller";
        String clean = raw.replaceAll("(?i)\\s*\\(glfw\\)\\s*", " ").trim();
        return clean.isEmpty() ? "Controller" : clean;
    }

    static String model(String name) {
        return model(name, null);
    }

    static String model(String name, String guid) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (containsAny(lower, "razer", "wolverine", "raiju", "wildcat", "kishi")) {
            return "razer";
        }
        if (containsAny(lower, "scuf", "envision", "reflex", "instinct", "hexgaming", "battle beaver",
                "aimcontroller", "aim controller", "nacon", "revolution", "victrix", "eswap",
                "thrustmaster", "turtle beach", "powera", "fusion pro", "ops v3", "pdp")) {
            return "scuf";
        }
        if (containsAny(lower, "gamesir", "flydigi", "vader", "direwolf", "gulikit", "kingkong",
                "bigbig", "easysmx", "machenike", "beitong", "manba", "cyclone", "kaleid", "tarantula")
                || (lower.contains("apex") && containsAny(lower, "2", "3", "4", "5", "pro"))) {
            return "gamesir";
        }
        if (containsAny(lower, "8bitdo", "sn30", "sf30", "m30", "hori", "steelseries", "stratus", "logitech")) {
            return "8bitdo";
        }
        if (containsAny(lower, "playstation", "dualshock", "dualsense", "sony", "ps3", "ps4", "ps5")) {
            return "playstation";
        }
        if (containsAny(lower, "nintendo", "switch", "pro controller", "joy-con", "joycon")) {
            return "switch";
        }
        int vid = vendorId(guid);
        return switch (vid) {
            case 0x1532 -> "razer";
            case 0x2E95, 0x146B, 0x0E6F, 0x10F5, 0x20D6, 0x044F -> "scuf";
            case 0x3537, 0x37D7 -> "gamesir";
            case 0x2DC8, 0x0F0D, 0x046D, 0x1038 -> "8bitdo";
            case 0x054C -> "playstation";
            case 0x057E -> "switch";
            default -> "xbox";
        };
    }

    static String layout(String name) {
        return layout(name, null);
    }

    static String layout(String name, String guid) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (containsAny(lower, "playstation", "dualshock", "dualsense", "sony", "ps3", "ps4", "ps5",
                "nacon", "revolution", "reflex", "impact", "infinity4ps", "raiju")) {
            return "playstation";
        }
        if (containsAny(lower, "nintendo", "switch", "joy-con", "joycon")) {
            return "switch";
        }
        int vid = vendorId(guid);
        if (vid == 0x054C || vid == 0x146B) return "playstation";
        if (vid == 0x057E) return "switch";
        return "xbox";
    }

    // USB vendor ID sits little-endian at bytes 4..5 of an SDL GUID.
    static int vendorId(String guid) {
        if (guid == null || guid.length() < 12) {
            return 0;
        }
        String lower = guid.toLowerCase(Locale.ROOT);
        if (lower.startsWith("78696e70")) {
            return 0;
        }
        try {
            int lo = Integer.parseInt(lower.substring(8, 10), 16);
            int hi = Integer.parseInt(lower.substring(10, 12), 16);
            return (hi << 8) | lo;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    static String buttonLabel(String layout, int index) {
        String[] table = switch (layout) {
            case "playstation" -> PS_LABELS;
            case "switch" -> SWITCH_LABELS;
            default -> XBOX_LABELS;
        };
        if (index < 0 || index >= table.length) return "?";
        return table[index];
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }
}
