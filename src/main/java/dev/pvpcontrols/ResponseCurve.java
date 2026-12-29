package dev.pvpcontrols;

import java.util.Locale;

enum ResponseCurve {
    LINEAR("Linear", 1.0, "Even speed from center to edge."),
    AGGRESSIVE("Aggressive", 0.7, "Faster response right off center."),
    RELAXED("Relaxed", 1.5, "Gentle near center, ramps up past halfway."),
    WIDE("Wide", 2.2, "More room for small adjustments before ramping."),
    EXTRA_WIDE("Extra Wide", 3.0, "Finest center control, full speed at the edge."),
    CUSTOM("Custom", -1.0, "Uses your custom curve value.");

    final String label;
    final double exponent;
    final String description;

    ResponseCurve(String label, double exponent, String description) {
        this.label = label;
        this.exponent = exponent;
        this.description = description;
    }

    static ResponseCurve parse(String value) {
        if (value == null || value.isBlank()) {
            return CUSTOM;
        }
        String key = value.strip().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        for (ResponseCurve c : values()) {
            if (c.name().equals(key)) {
                return c;
            }
        }
        return CUSTOM;
    }

    static ResponseCurve matchExponent(double exp) {
        for (ResponseCurve c : values()) {
            if (c != CUSTOM && Math.abs(c.exponent - exp) < 0.01) {
                return c;
            }
        }
        return CUSTOM;
    }

    double apply(double linear, double customExponent) {
        double exp = this == CUSTOM ? customExponent : this.exponent;
        return Math.pow(linear, exp);
    }
}
