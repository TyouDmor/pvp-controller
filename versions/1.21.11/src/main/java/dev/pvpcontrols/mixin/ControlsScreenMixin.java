package dev.pvpcontrols.mixin;

import dev.pvpcontrols.ControllerScreen;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ControlsScreen.class)
abstract class ControlsScreenMixin extends OptionsSubScreen {
    private ControlsScreenMixin(Screen lastScreen, Options options, Component title) {
        super(lastScreen, options, title);
    }

    @Inject(method = "addOptions", at = @At("TAIL"))
    private void pvpcontrols$addButton(CallbackInfo ci) {
        this.list.addSmall(java.util.List.of(Button.builder(Component.literal("PVP Controller..."),
                b -> this.minecraft.setScreen(new ControllerScreen(this, this.options))).width(310).build()));
    }
}
