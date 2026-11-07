package iriscr.mixin;

import net.coderbot.iris.Iris;
import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.ScaledResolution;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Honors the pack's vignette switch after final, before the ordinary HUD and GUI. */
@Mixin(GuiIngame.class)
public abstract class VignetteMixin {
    @Inject(method = "renderVignette", at = @At("HEAD"), cancellable = true)
    private void iriscr$vignette(float light, ScaledResolution resolution, CallbackInfo ci) {
        if (IrisApi.getInstance().isShaderPackInUse() && !Iris.getPipelineManager().getPipelineNullable().shouldRenderVignette()) ci.cancel();
    }
}
