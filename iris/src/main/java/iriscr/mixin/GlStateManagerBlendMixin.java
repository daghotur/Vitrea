package iriscr.mixin;

import com.gtnewhorizons.angelica.glsm.GLSMBlend;
import net.minecraft.client.renderer.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Native profiles must use the same blend state as redirected GL and Iris state layers. */
@Mixin(GlStateManager.class)
public abstract class GlStateManagerBlendMixin {
    @Inject(method = "enableBlend()V", at = @At("HEAD"), cancellable = true, require = 1)
    private static void iriscr$enableBlend(CallbackInfo ci) {
        GLSMBlend.enableBlend();
        ci.cancel();
    }

    @Inject(method = "disableBlend()V", at = @At("HEAD"), cancellable = true, require = 1)
    private static void iriscr$disableBlend(CallbackInfo ci) {
        GLSMBlend.disableBlend();
        ci.cancel();
    }

    @Inject(method = "blendFunc(II)V", at = @At("HEAD"), cancellable = true, require = 1)
    private static void iriscr$blendFunc(int source, int destination, CallbackInfo ci) {
        GLSMBlend.glBlendFunc(source, destination);
        ci.cancel();
    }

    @Inject(method = "tryBlendFuncSeparate(IIII)V", at = @At("HEAD"), cancellable = true, require = 1)
    private static void iriscr$blendFuncSeparate(int sourceRgb, int destinationRgb, int sourceAlpha, int destinationAlpha, CallbackInfo ci) {
        GLSMBlend.tryBlendFuncSeparate(sourceRgb, destinationRgb, sourceAlpha, destinationAlpha);
        ci.cancel();
    }
}
