package dev.pvpcontrols;

import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class DriftCalibrationScreen extends Screen {
    private enum Phase {
        READY,
        MEASURING,
        SAVED,
        MOVED
    }

    private static final int CARD_W = 280;
    private static final int CARD_H = 196;
    private static final long SETTLE_NANOS = 250_000_000L;
    private static final long DURATION_NANOS = 2_250_000_000L;

    private final Screen returnParent;
    private final Options options;
    private final DriftProfile.Recorder recorder = new DriftProfile.Recorder();

    private Phase phase = Phase.READY;
    private long startNanos;
    private float progress;
    private double liveLx, liveLy, liveRx, liveRy;
    private DriftProfile lastSaved;
    private String deviceKey;
    private String deviceLabel;

    public DriftCalibrationScreen(Screen returnParent, Options options) {
        super(Component.literal("Anti-Drift"));
        this.returnParent = returnParent;
        this.options = options;
        refreshDevice();
    }

    private void refreshDevice() {
        String name = PadClient.isActive() ? PadClient.activeName() : PadClient.detectedName();
        String guid = PadClient.isActive() ? PadClient.activeGuid() : PadClient.detectedGuid();
        this.deviceLabel = name == null ? null : GamepadBrand.displayName(name);
        this.deviceKey = name == null ? null : DriftProfile.deviceId(guid, name);
        Settings s = PadClient.settings();
        this.lastSaved = (s != null && this.deviceKey != null) ? s.driftProfile(this.deviceKey) : null;
    }

    @Override
    protected void init() {
        clearWidgets();
        PadClient.setUiCapture(true);

        int cardX = (this.width - CARD_W) / 2;
        int cardY = (this.height - CARD_H) / 2;
        int btnY = cardY + CARD_H - 30;
        int btnW = 112;
        int gap = 12;
        int pairX = cardX + (CARD_W - (btnW * 2 + gap)) / 2;

        switch (phase) {
            case READY -> {
                if (deviceKey != null) {
                    addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
                            .bounds(pairX, btnY, btnW, 20).build());
                    addRenderableWidget(Button.builder(Component.literal("Start Measuring"), b -> startMeasuring())
                            .bounds(pairX + btnW + gap, btnY, btnW, 20).build());
                    if (lastSaved != null) {
                        addRenderableWidget(Button.builder(Component.literal("Clear Saved"), b -> clearSaved())
                                .bounds(cardX + (CARD_W - 100) / 2, btnY - 24, 100, 18).build());
                    }
                } else {
                    addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
                            .bounds(cardX + (CARD_W - btnW) / 2, btnY, btnW, 20).build());
                }
            }
            case MEASURING -> addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> cancelMeasuring())
                    .bounds(cardX + (CARD_W - btnW) / 2, btnY, btnW, 20).build());
            case SAVED -> {
                addRenderableWidget(Button.builder(Component.literal("Measure Again"), b -> startMeasuring())
                        .bounds(pairX, btnY, btnW, 20).build());
                addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                        .bounds(pairX + btnW + gap, btnY, btnW, 20).build());
            }
            case MOVED -> {
                addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
                        .bounds(pairX, btnY, btnW, 20).build());
                addRenderableWidget(Button.builder(Component.literal("Try Again"), b -> startMeasuring())
                        .bounds(pairX + btnW + gap, btnY, btnW, 20).build());
            }
        }
    }

    private void startMeasuring() {
        refreshDevice();
        if (deviceKey == null) {
            return;
        }
        recorder.reset();
        startNanos = System.nanoTime();
        progress = 0f;
        phase = Phase.MEASURING;
        init();
    }

    private void cancelMeasuring() {
        recorder.reset();
        progress = 0f;
        phase = Phase.READY;
        init();
    }

    private void clearSaved() {
        Settings cur = PadClient.settings();
        if (cur != null && deviceKey != null) {
            PadClient.updateSettings(cur.withoutDrift(deviceKey));
        }
        lastSaved = null;
        init();
    }

    private void pollSample() {
        Sample s = PadClient.readRawSample();
        if (s == null) {
            liveLx = liveLy = liveRx = liveRy = 0;
            return;
        }
        liveLx = s.x();
        liveLy = s.y();
        liveRx = s.rx();
        liveRy = s.ry();

        if (phase != Phase.MEASURING) {
            return;
        }
        long elapsed = System.nanoTime() - startNanos;
        if (elapsed >= SETTLE_NANOS) {
            recorder.add(s.x(), s.y(), s.rx(), s.ry());
            if (recorder.wasBumped()) {
                phase = Phase.MOVED;
                init();
                return;
            }
        }
        progress = (float) Math.clamp(elapsed / (double) DURATION_NANOS, 0.0, 1.0);
        if (elapsed >= DURATION_NANOS) {
            DriftProfile profile = recorder.finish();
            if (profile == null) {
                phase = Phase.MOVED;
            } else {
                Settings cur = PadClient.settings();
                if (cur != null && deviceKey != null) {
                    PadClient.updateSettings(cur.withDrift(deviceKey, profile));
                }
                lastSaved = profile;
                phase = Phase.SAVED;
            }
            init();
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xB8090B10);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        pollSample();
        this.extractBackground(g, mouseX, mouseY, partialTick);

        int cardX = (this.width - CARD_W) / 2;
        int cardY = (this.height - CARD_H) / 2;
        int centerX = cardX + CARD_W / 2;

        g.fill(cardX, cardY, cardX + CARD_W, cardY + CARD_H, 0xF515171F);
        g.outline(cardX, cardY, CARD_W, CARD_H, 0xFF2F3545);
        g.fill(cardX + 1, cardY + 1, cardX + CARD_W - 1, cardY + 3, 0xFF4E8DF5);

        g.centeredText(this.font, this.title, centerX, cardY + 12, 0xFFFFFFFF);
        String subtitle = switch (phase) {
            case READY -> deviceLabel == null ? "Connect a controller first." : "Leave the controller still.";
            case MEASURING -> "Measuring... keep the sticks untouched.";
            case SAVED -> "Drift saved for " + (deviceLabel == null ? "controller" : deviceLabel) + ".";
            case MOVED -> "Stick moved. Keep it still and try again.";
        };
        g.centeredText(this.font, this.font.plainSubstrByWidth(subtitle, CARD_W - 24),
                centerX, cardY + 26, phase == Phase.MOVED ? 0xFFF26D7D : 0xFFA7B0C0);

        drawStickBox(g, centerX - 66, cardY + 46, "L", liveLx, liveLy,
                lastSaved == null ? 0 : lastSaved.leftRadX(),
                lastSaved == null ? 0 : lastSaved.leftRadY());
        drawStickBox(g, centerX + 14, cardY + 46, "R", liveRx, liveRy,
                lastSaved == null ? 0 : lastSaved.rightRadX(),
                lastSaved == null ? 0 : lastSaved.rightRadY());

        if (phase == Phase.MEASURING) {
            int barW = CARD_W - 48;
            int barX = cardX + 24;
            int barY = cardY + 114;
            g.fill(barX, barY, barX + barW, barY + 6, 0xFF0E1016);
            g.outline(barX, barY, barW, 6, 0xFF2D3342);
            int fillW = (int) Math.round(barW * progress);
            if (fillW > 0) {
                g.fill(barX + 1, barY + 1, barX + Math.max(2, fillW - 1), barY + 5, 0xFF4E8DF5);
            }
        } else if (lastSaved != null) {
            String saved = String.format(java.util.Locale.ROOT, "Saved: L %.1f%% · R %.1f%%",
                    lastSaved.leftRadius() * 100.0, lastSaved.rightRadius() * 100.0);
            g.centeredText(this.font, saved, centerX, cardY + 114, 0xFF7FA6EE);
        } else if (deviceLabel != null) {
            g.centeredText(this.font, "Not calibrated yet", centerX, cardY + 114, 0xFF7E8799);
        }

        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void drawStickBox(GuiGraphicsExtractor g, int x, int y, String label,
                              double sx, double sy, double radX, double radY) {
        int size = 52;
        int midX = x + size / 2;
        int midY = y + size / 2;
        g.fill(x, y, x + size, y + size, 0xFF0E1016);
        g.outline(x, y, size, size, 0xFF2D3342);
        g.fill(midX, y + 4, midX + 1, y + size - 4, 0xFF222736);
        g.fill(x + 4, midY, x + size - 4, midY + 1, 0xFF222736);
        if (radX > 0 || radY > 0) {
            int rx = Math.max(2, (int) Math.round(radX * (size / 2 - 4)));
            int ry = Math.max(2, (int) Math.round(radY * (size / 2 - 4)));
            g.outline(midX - rx, midY - ry, rx * 2, ry * 2, 0x884E8DF5);
        }
        int dotX = midX + (int) Math.round(Math.clamp(sx, -1.0, 1.0) * (size / 2 - 5));
        int dotY = midY + (int) Math.round(Math.clamp(sy, -1.0, 1.0) * (size / 2 - 5));
        g.fill(dotX - 2, dotY - 2, dotX + 3, dotY + 3, phase == Phase.MOVED ? 0xFFF26D7D : 0xFF5DD39E);
        g.text(this.font, label, x + 4, y + 3, 0xFF7E8799);
    }

    @Override
    public void removed() {
        PadClient.setUiCapture(false);
        super.removed();
    }

    @Override
    public void onClose() {
        PadClient.setUiCapture(false);
        this.minecraft.gui.setScreen(new ControllerScreen(this.returnParent, this.options));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
