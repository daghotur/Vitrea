package iriscr.mixin;

import iriscr.config.IrisSettings;
import net.coderbot.iris.texture.pbr.PBRTextureManager;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Releases PBR textures before a native albedo texture is deleted or receives a new GL name. */
@Mixin(AbstractTexture.class)
public abstract class PbrTextureDeleteMixin {
    @Shadow protected int glTextureId;

    @Inject(method = "deleteGlTexture", at = @At("HEAD"))
    private void iriscr$deletePbr(CallbackInfo ci) {
        if (IrisSettings.enableIris && glTextureId >= 0) PBRTextureManager.INSTANCE.onDeleteTexture(glTextureId);
    }
}
