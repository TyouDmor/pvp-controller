package dev.pvpcontrols.mixin;

import dev.pvpcontrols.*;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
abstract class KeyboardMixin implements ClientInputs.Keyboard {
    @Shadow @Final private Minecraft minecraft;

    @Override @Invoker("keyPress")
    public abstract void pvpcontrols$key(long window, int action, KeyEvent event);

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void pvpcontrols$merge(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (window == minecraft.getWindow().handle()
                && !PadClient.allowPhysical(Output.key(event.key()), event, action)) ci.cancel();
    }
}
