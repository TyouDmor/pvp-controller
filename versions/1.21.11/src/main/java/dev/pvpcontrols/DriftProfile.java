package dev.pvpcontrols;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

record DriftProfile(double leftX, double leftY, double leftRadX, double leftRadY,
                    double rightX, double rightY, double rightRadX, double rightRadY) {
    static final DriftProfile NONE = new DriftProfile(0, 0, 0, 0, 0, 0, 0, 0);
    private static final double MARGIN = 0.004;
    private static final double MAX_NOISE_RADIUS = 0.18;
    private static final double MAX_ALLOWED_CENTER = 0.35;
    private static final double BUMP_THRESHOLD = 0.45;

    double leftRadius() {
        return Math.max(leftRadX, leftRadY);
    }

    double rightRadius() {
        return Math.max(rightRadX, rightRadY);
    }

    static final class Recorder {
        private final List<double[]> samples = new ArrayList<>();
        private boolean bumped;

        void reset() {
            samples.clear();
            bumped = false;
        }

        void add(double lx, double ly, double rx, double ry) {
            if (Math.hypot(lx, ly) > BUMP_THRESHOLD || Math.hypot(rx, ry) > BUMP_THRESHOLD) {
                bumped = true;
                return;
            }
            samples.add(new double[]{lx, ly, rx, ry});
        }

        boolean wasBumped() {
            return bumped;
        }

        DriftProfile finish() {
            if (bumped || samples.size() < 10) {
                return null;
            }
            int n = samples.size();
            double[] lx = new double[n];
            double[] ly = new double[n];
            double[] rx = new double[n];
            double[] ry = new double[n];
            for (int i = 0; i < n; i++) {
                double[] s = samples.get(i);
                lx[i] = s[0];
                ly[i] = s[1];
                rx[i] = s[2];
                ry[i] = s[3];
            }
            double cxL = median(lx);
            double cyL = median(ly);
            double cxR = median(rx);
            double cyR = median(ry);
            if (Math.hypot(cxL, cyL) > MAX_ALLOWED_CENTER || Math.hypot(cxR, cyR) > MAX_ALLOWED_CENTER) {
                return null;
            }
            double[] dLx = new double[n], dLy = new double[n];
            double[] dRx = new double[n], dRy = new double[n];
            for (int i = 0; i < n; i++) {
                double[] s = samples.get(i);
                dLx[i] = Math.abs(s[0] - cxL);
                dLy[i] = Math.abs(s[1] - cyL);
                dRx[i] = Math.abs(s[2] - cxR);
                dRy[i] = Math.abs(s[3] - cyR);
            }
            double rLx = axisNoise(dLx);
            double rLy = axisNoise(dLy);
            double rRx = axisNoise(dRx);
            double rRy = axisNoise(dRy);
            if (rLx < 0 || rLy < 0 || rRx < 0 || rRy < 0) {
                return null;
            }
            return new DriftProfile(cxL, cyL, rLx, rLy, cxR, cyR, rRx, rRy);
        }

        private static double axisNoise(double[] deltas) {
            Arrays.sort(deltas);
            int p99 = Math.min(deltas.length - 1, (int) Math.floor(deltas.length * 0.99));
            double value = deltas[p99];
            if (value > 0.25) {
                return -1;
            }
            return Math.min(value + MARGIN, MAX_NOISE_RADIUS);
        }

        private static double median(double[] values) {
            double[] copy = Arrays.copyOf(values, values.length);
            Arrays.sort(copy);
            int mid = copy.length / 2;
            return (copy.length % 2 == 0) ? (copy[mid - 1] + copy[mid]) / 2.0 : copy[mid];
        }
    }

    Sample compensate(Sample raw) {
        if (raw == null || this.equals(NONE)) {
            return raw;
        }
        double[] left = adjust(raw.x(), raw.y(), leftX, leftY, leftRadX, leftRadY);
        double[] right = adjust(raw.rx(), raw.ry(), rightX, rightY, rightRadX, rightRadY);
        return new Sample(left[0], left[1], right[0], right[1], raw.lt(), raw.rt(), raw.buttons());
    }

    private static double[] adjust(double x, double y, double cx, double cy, double radX, double radY) {
        double ax = x - cx;
        double ay = y - cy;
        double mag = Math.hypot(ax, ay);
        if (mag == 0) {
            return new double[]{0, 0};
        }
        // Tight per-axis ellipse so drift on one axis never inflates the other axis's threshold.
        double nx = radX > 0 ? ax / radX : (ax == 0 ? 0 : 2.0);
        double ny = radY > 0 ? ay / radY : (ay == 0 ? 0 : 2.0);
        if ((nx * nx + ny * ny) <= 1.0) {
            return new double[]{0, 0};
        }
        double maxTravel = Math.max(0.2, 1.0 - Math.hypot(cx, cy));
        double norm = Math.clamp(mag / maxTravel, 0.0, 1.0);
        double scale = norm / mag;
        return new double[]{Math.clamp(ax * scale, -1.0, 1.0), Math.clamp(ay * scale, -1.0, 1.0)};
    }

    String serialize() {
        return String.format(Locale.ROOT, "%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f",
                leftX, leftY, leftRadX, leftRadY, rightX, rightY, rightRadX, rightRadY);
    }

    static DriftProfile parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split(",");
        try {
            if (parts.length == 6) {
                double lx = Double.parseDouble(parts[0].strip());
                double ly = Double.parseDouble(parts[1].strip());
                double lr = Double.parseDouble(parts[2].strip());
                double rx = Double.parseDouble(parts[3].strip());
                double ry = Double.parseDouble(parts[4].strip());
                double rr = Double.parseDouble(parts[5].strip());
                if (!(finite(lx) && finite(ly) && finite(lr) && finite(rx) && finite(ry) && finite(rr))) {
                    return null;
                }
                return clamped(lx, ly, lr, lr, rx, ry, rr, rr);
            }
            if (parts.length == 8) {
                double lx = Double.parseDouble(parts[0].strip());
                double ly = Double.parseDouble(parts[1].strip());
                double lrx = Double.parseDouble(parts[2].strip());
                double lry = Double.parseDouble(parts[3].strip());
                double rx = Double.parseDouble(parts[4].strip());
                double ry = Double.parseDouble(parts[5].strip());
                double rrx = Double.parseDouble(parts[6].strip());
                double rry = Double.parseDouble(parts[7].strip());
                if (!(finite(lx) && finite(ly) && finite(lrx) && finite(lry)
                        && finite(rx) && finite(ry) && finite(rrx) && finite(rry))) {
                    return null;
                }
                return clamped(lx, ly, lrx, lry, rx, ry, rrx, rry);
            }
        } catch (NumberFormatException ex) {
            return null;
        }
        return null;
    }

    private static DriftProfile clamped(double lx, double ly, double lrx, double lry,
                                        double rx, double ry, double rrx, double rry) {
        return new DriftProfile(
                Math.clamp(lx, -MAX_ALLOWED_CENTER, MAX_ALLOWED_CENTER),
                Math.clamp(ly, -MAX_ALLOWED_CENTER, MAX_ALLOWED_CENTER),
                Math.clamp(lrx, 0.0, MAX_NOISE_RADIUS),
                Math.clamp(lry, 0.0, MAX_NOISE_RADIUS),
                Math.clamp(rx, -MAX_ALLOWED_CENTER, MAX_ALLOWED_CENTER),
                Math.clamp(ry, -MAX_ALLOWED_CENTER, MAX_ALLOWED_CENTER),
                Math.clamp(rrx, 0.0, MAX_NOISE_RADIUS),
                Math.clamp(rry, 0.0, MAX_NOISE_RADIUS));
    }

    static String deviceId(String guid, String name) {
        String base = (guid != null && !guid.isBlank()) ? guid : (name == null ? "default" : name);
        return base.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
    }

    private static boolean finite(double v) {
        return Double.isFinite(v);
    }
}
