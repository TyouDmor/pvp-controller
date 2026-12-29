package dev.pvpcontrols;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public final class GamepadPromptScreen extends Screen {
    private static final int CARD_W = 280;
    private static final int CARD_H = 196;
    private static final int IMG_W = 200;
    private static final int IMG_H = 112;
    private static final int TEX_W = 400;
    private static final int TEX_H = 224;

    private final Screen parent;
    private final String deviceName;
    private final Identifier texture;
    private boolean resolved;

    public GamepadPromptScreen(Screen parent, String deviceName) {
        this(parent, deviceName, null);
    }

    public GamepadPromptScreen(Screen parent, String deviceName, String guid) {
        super(Component.literal("Do you want to use this controller?"));
        this.parent = parent;
        this.deviceName = GamepadBrand.displayName(deviceName);
        this.texture = selectTexture(this.deviceName, guid);
    }

    static Identifier selectTexture(String name, String guid) {
        return Identifier.fromNamespaceAndPath("pvpcontrols",
                "textures/gui/controller_" + GamepadBrand.model(name, guid) + ".png");
    }

    @Override
    protected void init() {
        int cardX = (this.width - CARD_W) / 2;
        int cardY = (this.height - CARD_H) / 2;
        int btnY = cardY + CARD_H - 30;
        int btnW = 104;
        int gap = 12;
        int startX = cardX + (CARD_W - (btnW * 2 + gap)) / 2;

        addRenderableWidget(Button.builder(Component.literal("Deny"), b -> decide(false))
                .bounds(startX, btnY, btnW, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Accept"), b -> decide(true))
                .bounds(startX + btnW + gap, btnY, btnW, 20).build());
    }

    private void decide(boolean accept) {
        if (resolved) return;
        resolved = true;
        if (accept) PadClient.acceptPending();
        else PadClient.denyPending();
        this.minecraft.gui.setScreen(this.parent);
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

        g.centeredText(this.font, this.title, cardX + CARD_W / 2, cardY + 13, 0xFFFFFFFF);
        String label = this.font.plainSubstrByWidth(this.deviceName, CARD_W - 24);
        g.centeredText(this.font, label, cardX + CARD_W / 2, cardY + 26, 0xFFA7B0C0);

        int imgX = cardX + (CARD_W - IMG_W) / 2;
        int imgY = cardY + 42;
        g.fill(imgX - 1, imgY - 1, imgX + IMG_W + 1, imgY + IMG_H + 1, 0xFF252A38);
        g.fill(imgX, imgY, imgX + IMG_W, imgY + IMG_H, 0xFF15171F);
        g.blit(RenderPipelines.GUI_TEXTURED, this.texture, imgX, imgY, 0.0f, 0.0f, IMG_W, IMG_H, TEX_W, TEX_H, TEX_W, TEX_H);

        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
            decide(true);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        decide(false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
