package iriscr.mixin;

import net.coderbot.iris.Iris;
import net.coderbot.iris.pipeline.ShadowRenderer;
import net.coderbot.iris.pipeline.WorldRenderingPipeline;
import net.minecraft.client.renderer.entity.Render;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Shader shadow maps do not receive the vanilla round ground decal. */
@Mixin(Render.class)
public abstract class VanillaEntityShadowMixin {
    @Inject(method = "renderShadow", at = @At("HEAD"), cancellable = true)
    private void iriscr$vanillaShadow(CallbackInfo ci) {
        final WorldRenderingPipeline pipeline = Iris.getPipelineManager().getPipelineNullable();
        if (ShadowRenderer.ACTIVE || pipeline != null && pipeline.shouldDisableVanillaEntityShadows()) ci.cancel();
    }
}
