package dev.pvpcontrols;

import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ResponseCurveScreen extends Screen {
    private static final int CARD_W = 300;
    private static final int CARD_H = 224;
    private static final int GRAPH_SIZE = 104;

    private final Screen returnParent;
    private final Options options;
    private final ResponseCurve active;
    private ResponseCurve preview;
    private Button[] buttons = new Button[0];

    public ResponseCurveScreen(Screen returnParent, Options options) {
        super(Component.literal("Response Curve"));
        this.returnParent = returnParent;
        this.options = options;
        Settings cur = PadClient.settings();
        this.active = cur == null ? ResponseCurve.RELAXED : cur.curvePreset();
        this.preview = this.active;
    }

    @Override
    protected void init() {
        int cardX = (this.width - CARD_W) / 2;
        int cardY = (this.height - CARD_H) / 2;
        int btnX = cardX + 14;
        int btnY = cardY + 50;
        int btnW = 148;

        ResponseCurve[] all = ResponseCurve.values();
        this.buttons = new Button[all.length];
        for (int i = 0; i < all.length; i++) {
            ResponseCurve curve = all[i];
            String text = curve == active ? "> " + curve.label + " <" : curve.label;
            Button btn = Button.builder(Component.literal(text), b -> select(curve))
                    .bounds(btnX, btnY + i * 22, btnW, 20).build();
            this.buttons[i] = btn;
            addRenderableWidget(btn);
        }

        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
                .bounds(btnX, btnY + all.length * 22 + 8, CARD_W - 28, 20).build());
    }

    private void select(ResponseCurve curve) {
        Settings cur = PadClient.settings();
        if (cur != null) {
            double exp = curve == ResponseCurve.CUSTOM ? cur.lookCurve() : curve.exponent;
            PadClient.updateSettings(cur.withCurve(curve, exp));
        }
        onClose();
    }

    private void updatePreview() {
        ResponseCurve[] all = ResponseCurve.values();
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i].isHoveredOrFocused()) {
                this.preview = all[i];
                return;
            }
        }
        this.preview = this.active;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xB8090B10);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        updatePreview();
        this.extractBackground(g, mouseX, mouseY, partialTick);
        int cardX = (this.width - CARD_W) / 2;
        int cardY = (this.height - CARD_H) / 2;

        g.fill(cardX, cardY, cardX + CARD_W, cardY + CARD_H, 0xF515171F);
        g.outline(cardX, cardY, CARD_W, CARD_H, 0xFF2F3545);
        g.fill(cardX + 1, cardY + 1, cardX + CARD_W - 1, cardY + 3, 0xFF4E8DF5);

        g.text(this.font, preview.label, cardX + 14, cardY + 13, 0xFFFFFFFF);
        String desc = this.font.plainSubstrByWidth(preview.description, CARD_W - 28);
        g.text(this.font, desc, cardX + 14, cardY + 27, 0xFFA7B0C0);

        int gx = cardX + CARD_W - GRAPH_SIZE - 16;
        int gy = cardY + 56;
        drawGraph(g, gx, gy);

        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void drawGraph(GuiGraphicsExtractor g, int gx, int gy) {
        g.fill(gx, gy, gx + GRAPH_SIZE, gy + GRAPH_SIZE, 0xFF0E1016);
        g.outline(gx, gy, GRAPH_SIZE, GRAPH_SIZE, 0xFF2D3342);

        // Faint diagonal reference line
        for (int i = 0; i < GRAPH_SIZE; i += 4) {
            int px = gx + i;
            int py = gy + GRAPH_SIZE - 1 - i;
            g.fill(px, py, px + 1, py + 1, 0xFF3A4154);
        }

        Settings cur = PadClient.settings();
        double customExp = cur == null ? 1.8 : cur.lookCurve();
        for (int i = 0; i < GRAPH_SIZE; i++) {
            double t = i / (double) (GRAPH_SIZE - 1);
            double out = preview.apply(t, customExp);
            int px = gx + i;
            int py = gy + GRAPH_SIZE - 1 - (int) Math.round(out * (GRAPH_SIZE - 1));
            g.fill(px, py, px + 2, Math.min(py + 2, gy + GRAPH_SIZE), 0xFF4E8DF5);
        }
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(new ControllerScreen(this.returnParent, this.options));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
