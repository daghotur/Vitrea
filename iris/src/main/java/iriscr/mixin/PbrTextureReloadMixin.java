package iriscr.mixin;

import iriscr.config.IrisSettings;
import net.coderbot.iris.Iris;
import net.coderbot.iris.texture.format.TextureFormatLoader;
import net.coderbot.iris.texture.pbr.PBRResourceIndex;
import net.coderbot.iris.texture.pbr.PBRTextureManager;
import net.coderbot.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.IResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Invalidates PBR objects and resource answers after native texture/resource-pack reload. */
@Mixin(TextureManager.class)
public abstract class PbrTextureReloadMixin {
    @Inject(method = "onResourceManagerReload", at = @At("TAIL"))
    private void iriscr$reloadPbr(IResourceManager manager, CallbackInfo ci) {
        if (!IrisSettings.enableIris) return;
        try {
            TextureFormatLoader.reload(manager);
        } catch (Exception e) {
            Iris.logger.error("Failed to reload the shader pipeline for a texture format change", e);
        }
        PBRTextureManager.INSTANCE.clear();
        PBRResourceIndex.start(manager);
        CapturedRenderingState.INSTANCE.incrementTextureReloadCount();
        PBRTextureManager.notifyPBRTexturesChanged();
    }
}
