package iriscr.mixin;

import com.gtnewhorizons.angelica.glsm.RenderSystem;
import iriscr.platform.GlVersions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** p0004 appends an extra zero to driver GLSL strings such as 3.30. */
@Mixin(value = RenderSystem.class, remap = false)
public abstract class GlslVersionMixin {
    @Inject(method = "parseGlVersionString", at = @At("HEAD"), cancellable = true, remap = false)
    private static void iriscr$version(String text, CallbackInfoReturnable<String> result) {
        result.setReturnValue(GlVersions.parse(text));
    }
}
