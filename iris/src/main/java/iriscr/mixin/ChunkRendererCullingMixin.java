package iriscr.mixin;

import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProviderHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The shadow camera sees faces the player camera would cull. */
@Mixin(targets = "org.taumc.celeritas.impl.render.terrain.VintageRenderSectionManager$ChunkRenderer", remap = false)
public abstract class ChunkRendererCullingMixin {
    @Inject(method = "useBlockFaceCulling", at = @At("RETURN"), cancellable = true)
    private void iriscr$shadowCulling(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && !IrisShaderProviderHolder.shouldUseFaceCulling()) cir.setReturnValue(false);
    }
}
