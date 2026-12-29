package dev.pvpcontrols;

import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ResetPromptScreen extends Screen {
    private static final int CARD_W = 240;
    private static final int CARD_H = 158;

    private final Screen returnParent;
    private final Options options;

    public ResetPromptScreen(Screen returnParent, Options options) {
        super(Component.literal("Reset settings"));
        this.returnParent = returnParent;
        this.options = options;
    }

    @Override
    protected void init() {
        int cardX = (this.width - CARD_W) / 2;
        int cardY = (this.height - CARD_H) / 2;
        int btnW = CARD_W - 36;
        int x = cardX + 18;
        int y = cardY + 46;

        addRenderableWidget(Button.builder(Component.literal("All Settings"), b -> applyReset(0))
                .bounds(x, y, btnW, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Only Cursor & Aim"), b -> applyReset(1))
                .bounds(x, y + 25, btnW, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Only Keybinds"), b -> applyReset(2))
                .bounds(x, y + 50, btnW, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
                .bounds(x, y + 80, btnW, 20).build());
    }

    private void applyReset(int mode) {
        Settings cur = PadClient.settings();
        if (cur == null) {
            PadClient.updateSettings(Settings.defaults());
        } else {
            Settings next = switch (mode) {
                case 1 -> cur.resetTuning();
                case 2 -> cur.resetBindings();
                default -> Settings.defaults();
            };
            PadClient.updateSettings(next);
        }
        onClose();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xB8090B10);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        this.extractBackground(g, mouseX, mouseY, partialTick);
        int cardX = (this.width - CARD_W) / 2;
        int cardY = (this.height - CARD_H) / 2;

        g.fill(cardX, cardY, cardX + CARD_W, cardY + CARD_H, 0xF515171F);
        g.outline(cardX, cardY, CARD_W, CARD_H, 0xFF2F3545);
        g.fill(cardX + 1, cardY + 1, cardX + CARD_W - 1, cardY + 3, 0xFF4E8DF5);

        g.centeredText(this.font, this.title, cardX + CARD_W / 2, cardY + 14, 0xFFFFFFFF);
        g.centeredText(this.font, "Choose what to reset.", cardX + CARD_W / 2, cardY + 28, 0xFFA7B0C0);

        super.extractRenderState(g, mouseX, mouseY, partialTick);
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
