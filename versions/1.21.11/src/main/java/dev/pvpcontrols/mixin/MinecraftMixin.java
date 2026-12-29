package dev.pvpcontrols.mixin;

import dev.pvpcontrols.PadClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "runTick", at = @At("HEAD"))
    private void pvpcontrols$frame(boolean render, CallbackInfo ci) {
        PadClient.frame((Minecraft)(Object)this);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void pvpcontrols$close(CallbackInfo ci) { PadClient.suspend(); }
}
