package iriscr.mixin;

import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProviderHolder;
import org.embeddedt.embeddium.impl.render.chunk.RenderSectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * forge122 builds its section manager without shadow render lists; an Iris pipeline with a shadow pass needs them, and
 * isInShadowPass must report the shadow pass so the shadow lists are searched and drawn.
 */
@Mixin(value = RenderSectionManager.class, remap = false)
public abstract class RenderSectionManagerShadowMixin {
    @ModifyArg(method = "<init>(Lorg/embeddedt/embeddium/impl/render/chunk/RenderPassConfiguration;Ljava/util/function/Supplier;Ljava/util/function/BiFunction;ILorg/embeddedt/embeddium/impl/gl/device/CommandList;III)V",
        at = @At(value = "INVOKE", target = "Lorg/embeddedt/embeddium/impl/render/chunk/RenderSectionManager;<init>(Lorg/embeddedt/embeddium/impl/render/chunk/RenderPassConfiguration;Ljava/util/function/Supplier;Ljava/util/function/BiFunction;ILorg/embeddedt/embeddium/impl/gl/device/CommandList;IIIZ)V"),
        index = 8)
    private static boolean iriscr$shadowLists(boolean hasShadowPass) {
        return hasShadowPass || IrisShaderProviderHolder.wantsShadowRenderLists();
    }

    @Inject(method = "isInShadowPass", at = @At("HEAD"), cancellable = true)
    private void iriscr$shadowPass(CallbackInfoReturnable<Boolean> cir) {
        if (((RenderSectionManager) (Object) this).hasShadowPass() && IrisShaderProviderHolder.isShadowPass()) cir.setReturnValue(true);
    }
}
