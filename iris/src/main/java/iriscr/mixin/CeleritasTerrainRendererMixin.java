package iriscr.mixin;

import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProvider;
import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProviderHolder;
import net.coderbot.iris.pipeline.ShadowRenderer;
import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderMatrices;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.terrain.SimpleWorldRenderer;
import org.embeddedt.embeddium.impl.shadow.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

/** Section meshes use the Iris layout while shaders are active, and shadow terrain is drawn with the shadow camera. */
@Mixin(value = CeleritasWorldRenderer.class, remap = false)
public abstract class CeleritasTerrainRendererMixin {
    @Inject(method = "chooseVertexType", at = @At("RETURN"), cancellable = true)
    private void iriscr$irisVertexType(CallbackInfoReturnable<ChunkVertexType> cir) {
        final IrisShaderProvider provider = IrisShaderProviderHolder.getProvider();
        if (provider != null) cir.setReturnValue(provider.getVertexType(cir.getReturnValue()));
    }

    @Inject(method = "createChunkRenderMatrices", at = @At("HEAD"), cancellable = true)
    private void iriscr$shadowMatrices(CallbackInfoReturnable<ChunkRenderMatrices> cir) {
        if (((SimpleWorldRenderer<?, ?, ?, ?, ?>) (Object) this).isInShadowPass()) {
            cir.setReturnValue(new ChunkRenderMatrices(new Matrix4f().set(ShadowRenderer.PROJECTION.get(new float[16])),
                new Matrix4f().set(ShadowRenderer.MODELVIEW.get(new float[16]))));
        }
    }
}
