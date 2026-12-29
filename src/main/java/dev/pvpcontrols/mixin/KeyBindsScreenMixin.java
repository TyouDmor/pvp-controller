package dev.pvpcontrols.mixin;

import dev.pvpcontrols.PadClient;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(KeyBindsScreen.class)
abstract class KeyBindsScreenMixin implements PadClient.KeyBindsAccess {
    @Shadow private KeyBindsList keyBindsList;

    @Override
    public void pvpcontrols$refresh() {
        if (this.keyBindsList != null) this.keyBindsList.resetMappingAndUpdateButtons();
    }
}
