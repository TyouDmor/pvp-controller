package dev.pvpcontrols;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class PadMapper {
    interface Sink {
        void edge(Output output, boolean down);
        void move(double dx, double dy, boolean cursor);
    }

    private static final Output DEFAULT_LEFT = Output.key(InputConstants.KEY_A);
    private static final Output DEFAULT_RIGHT = Output.key(InputConstants.KEY_D);
    private static final Output DEFAULT_UP = Output.key(InputConstants.KEY_W);
    private static final Output DEFAULT_DOWN = Output.key(InputConstants.KEY_S);

    private Settings settings;
    private final Sink sink;
    private final Set<Output> held = new LinkedHashSet<>();
    private final boolean[] switches = new boolean[6]; // left, right, up, down, LT, RT

    private Output moveLeft = DEFAULT_LEFT;
    private Output moveRight = DEFAULT_RIGHT;
    private Output moveUp = DEFAULT_UP;
    private Output moveDown = DEFAULT_DOWN;
    private double lookScale = 1.0;
    private double cursorScale = 1.0;
    private boolean armed;
    private boolean armStarted;
    private long armStartNanos;
    private long lastFrame;
    private double remX;
    private double remY;

    PadMapper(Settings settings, Sink sink) {
        this.settings = settings;
        this.sink = sink;
    }

    void setSettings(Settings next) {
        this.settings = next;
    }

    void setMoveKeys(Output left, Output right, Output up, Output down) {
        this.moveLeft = left != null ? left : DEFAULT_LEFT;
        this.moveRight = right != null ? right : DEFAULT_RIGHT;
        this.moveUp = up != null ? up : DEFAULT_UP;
        this.moveDown = down != null ? down : DEFAULT_DOWN;
    }

    void setScales(double lookScale, double cursorScale) {
        this.lookScale = Double.isFinite(lookScale) && lookScale > 0 ? lookScale : 1.0;
        this.cursorScale = Double.isFinite(cursorScale) && cursorScale > 0 ? cursorScale : 1.0;
    }

    void reset() {
        armed = false;
        armStarted = false;
        armStartNanos = 0;
        remX = 0;
        remY = 0;
        Arrays.fill(switches, false);
        for (Output out : List.copyOf(held)) {
            release(out);
        }
    }

    private void release(Output out) {
        if (held.remove(out)) {
            sink.edge(out, false);
        }
    }

    private boolean switchDown(int index, double value, double threshold) {
        switches[index] = value >= threshold * (switches[index] ? 0.8 : 1.0);
        return switches[index];
    }

    private boolean syncButtons(Set<Output> wanted) {
        for (Output out : List.copyOf(held)) {
            if (!wanted.contains(out)) {
                release(out);
            }
        }
        for (Output out : wanted) {
            if (!armed) {
                return false;
            }
            if (held.add(out)) {
                sink.edge(out, true);
            }
        }
        return armed;
    }

    private void updateLook(Sample sample, double radius, double seconds, boolean cursorMode) {
        if (radius <= settings.lookZone() || seconds <= 0) {
            remX = 0;
            remY = 0;
            return;
        }
        double linear = (Math.min(radius, 1) - settings.lookZone()) / (1 - settings.lookZone());
        double strength = cursorMode ? linear : settings.curvePreset().apply(linear, settings.lookCurve());
        double rate = settings.lookRate() * (cursorMode ? cursorScale : lookScale);
        double scale = rate * seconds * strength / radius;
        double rawDx = sample.rx() * scale * (cursorMode ? 1.0 : settings.lookHorizontalScale());
        double rawDy = sample.ry() * scale * (cursorMode ? 1.0 : settings.lookVerticalScale());

        if (Math.abs(sample.rx()) > 0.15 && rawDx * remX < 0) remX = 0;
        if (Math.abs(sample.ry()) > 0.15 && rawDy * remY < 0) remY = 0;

        remX += rawDx;
        remY += rawDy;
        long dx = (long) remX;
        long dy = (long) remY;
        remX -= dx;
        remY -= dy;

        if (dx != 0 || dy != 0) {
            sink.move(dx, dy, cursorMode);
        }
    }

    void frame(Sample sample, long now) {
        frame(sample, now, false);
    }

    void frame(Sample sample, long now, boolean cursorMode) {
        if (sample == null || !sample.valid()) {
            reset();
            return;
        }

        Set<Output> wanted = new LinkedHashSet<>();
        if (switchDown(0, -sample.x(), settings.moveZone())) wanted.add(moveLeft);
        if (switchDown(1, sample.x(), settings.moveZone())) wanted.add(moveRight);
        if (switchDown(2, -sample.y(), settings.moveZone())) wanted.add(moveUp);
        if (switchDown(3, sample.y(), settings.moveZone())) wanted.add(moveDown);

        boolean lt = switchDown(4, sample.lt(), settings.triggerPoint());
        boolean rt = switchDown(5, sample.rt(), settings.triggerPoint());
        Output[] bindings = settings.bindings();
        for (int i = 0; i < bindings.length; i++) {
            boolean down = switch (i) {
                case 15 -> lt;
                case 16 -> rt;
                default -> (sample.buttons() & (1 << i)) != 0;
            };
            if (down && bindings[i] != null) {
                wanted.add(bindings[i]);
            }
        }

        double radius = Math.hypot(sample.rx(), sample.ry());
        double seconds = Math.clamp((now - lastFrame) * 1e-9, 0, 0.05);
        lastFrame = now;

        if (!armed) {
            if (!armStarted) {
                armStarted = true;
                armStartNanos = now;
            }
            double armZone = Math.max(settings.lookZone(), 0.12);
            boolean waited = (now - armStartNanos) >= 500_000_000L;
            armed = wanted.isEmpty() && (radius <= armZone || waited);
            return;
        }

        if (syncButtons(wanted)) {
            updateLook(sample, radius, seconds, cursorMode);
        }
    }
}
