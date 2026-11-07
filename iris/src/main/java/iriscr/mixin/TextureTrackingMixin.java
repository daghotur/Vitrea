package iriscr.mixin;

import com.gtnewhorizons.angelica.client.rendering.TextureTracker;
import iriscr.config.IrisSettings;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractTexture.class)
public abstract class TextureTrackingMixin {
    @Shadow protected int glTextureId;
    @Inject(method = "getGlTextureId", at = @At("RETURN"))
    private void iriscr$track(CallbackInfoReturnable<Integer> ci) {
        if (IrisSettings.enableIris) TextureTracker.INSTANCE.trackTexture(ci.getReturnValue(), (AbstractTexture) (Object) this);
    }
    @Inject(method = "deleteGlTexture", at = @At("HEAD"))
    private void iriscr$delete(CallbackInfo ci) {
        if (IrisSettings.enableIris && glTextureId >= 0) TextureTracker.INSTANCE.onDeleteTexture(glTextureId);
    }
}
