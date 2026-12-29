package dev.pvpcontrols.mixin;

import com.mojang.blaze3d.platform.Window;
import dev.pvpcontrols.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.sdl.SDLMouse;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseMixin implements ClientInputs.Mouse {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Shadow private double xpos;
    @Shadow private double ypos;
    @Shadow private boolean ignoreFirstMove;

    @Shadow public abstract void onMove(long window, double xpos, double ypos, double dx, double dy);

    @Override @Invoker("onButton")
    public abstract void pvpcontrols$button(long window, MouseButtonInfo event, int action);

    @Override
    public void pvpcontrols$relative(double dx, double dy) {
        // Same deltas consumed by vanilla after onMove differences physical cursor positions.
        accumulatedDX += dx;
        accumulatedDY += dy;
    }

    @Override
    public void pvpcontrols$cursor(double dx, double dy) {
        Window window = minecraft.getWindow();
        double maxX = Math.max(0, window.getScreenWidth() - 1);
        double maxY = Math.max(0, window.getScreenHeight() - 1);
        double nx = Math.clamp(xpos + dx, 0, maxX);
        double ny = Math.clamp(ypos + dy, 0, maxY);
        ignoreFirstMove = false;
        SDLMouse.SDL_WarpMouseInWindow(window.handle(), (float) nx, (float) ny);
        onMove(window.handle(), nx, ny, dx, dy);
    }

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void pvpcontrols$merge(long window, MouseButtonInfo event, int action, CallbackInfo ci) {
        if (window == minecraft.getWindow().handle()
                && !PadClient.allowPhysical(Output.button(event.button()), event, action)) ci.cancel();
    }
}
