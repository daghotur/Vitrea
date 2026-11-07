package iriscr.mixin;

import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import net.coderbot.iris.texture.pbr.PBRAtlasHolder;
import net.coderbot.iris.texture.pbr.TextureAtlasExtension;
import net.minecraft.client.renderer.texture.TextureMap;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ticks the PBR atlases after the native albedo animation loop and preserves its texture binding. */
@Mixin(TextureMap.class)
public abstract class PbrAtlasMixin implements TextureAtlasExtension {
    @Unique private PBRAtlasHolder iriscr$pbrHolder;

    @Override public PBRAtlasHolder getPBRHolder() { return iriscr$pbrHolder; }

    @Override public PBRAtlasHolder getOrCreatePBRHolder() {
        if (iriscr$pbrHolder == null) iriscr$pbrHolder = new PBRAtlasHolder();
        return iriscr$pbrHolder;
    }

    @Inject(method = "updateAnimations", at = @At("TAIL"))
    private void iriscr$tickPbr(CallbackInfo ci) {
        if (iriscr$pbrHolder == null) return;
        final int texture = GLSMQueries.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            iriscr$pbrHolder.cycleAnimationFrames();
        } finally {
            GLSMTextures.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        }
    }
}
