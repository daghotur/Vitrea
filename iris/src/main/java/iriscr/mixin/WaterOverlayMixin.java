package iriscr.mixin;

import net.coderbot.iris.Iris;
import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraft.client.renderer.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets the shader pack supply the underwater overlay while keeping Forge's overlay event in its native place. */
@Mixin(ItemRenderer.class)
public abstract class WaterOverlayMixin {
    @Inject(method = "renderWaterOverlayTexture", at = @At("HEAD"), cancellable = true)
    private void iriscr$water(float ticks, CallbackInfo ci) {
        if (IrisApi.getInstance().isShaderPackInUse() && !Iris.getPipelineManager().getPipelineNullable().shouldRenderUnderwaterOverlay()) ci.cancel();
    }
}
