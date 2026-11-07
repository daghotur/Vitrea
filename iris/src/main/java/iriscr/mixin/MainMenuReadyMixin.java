package iriscr.mixin;

import iriscr.platform.IrisBootstrap;
import net.minecraft.client.gui.GuiMainMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiMainMenu.class)
public abstract class MainMenuReadyMixin {
    @Inject(method = "initGui", at = @At("TAIL"))
    private void iriscr$loadingComplete(CallbackInfo ci) { IrisBootstrap.loadingComplete(); }
}
