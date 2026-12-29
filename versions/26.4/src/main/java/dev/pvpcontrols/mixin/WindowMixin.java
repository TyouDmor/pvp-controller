package dev.pvpcontrols.mixin;

import com.mojang.blaze3d.platform.Window;
import dev.pvpcontrols.PadClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
abstract class WindowMixin {
    @Inject(method = "onFocus", at = @At("HEAD"))
    private void pvpcontrols$focus(boolean focused, CallbackInfo ci) {
        if (!focused) PadClient.lostFocus();
    }
}
