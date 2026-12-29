package dev.pvpcontrols.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.pvpcontrols.PadClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(InputConstants.class)
abstract class KeyStateMixin {
    @Inject(method = "isKeyDown", at = @At("HEAD"), cancellable = true)
    private static void pvpcontrols$held(int key, CallbackInfoReturnable<Boolean> cir) {
        if (PadClient.simulatedKey(key)) cir.setReturnValue(true);
    }
}
