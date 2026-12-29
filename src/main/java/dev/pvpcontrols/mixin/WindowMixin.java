package dev.pvpcontrols.mixin;

import com.mojang.blaze3d.platform.Window;
import dev.pvpcontrols.PadClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
abstract class WindowMixin {
    @Shadow public abstract long handle();

    @Inject(method = "onFocus", at = @At("HEAD"))
    private void pvpcontrols$focus(long window, boolean focused, CallbackInfo ci) {
        if (window == handle() && !focused) PadClient.lostFocus();
    }
}
