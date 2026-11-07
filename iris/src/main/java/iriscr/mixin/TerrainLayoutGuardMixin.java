package iriscr.mixin;

import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProvider;
import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProviderHolder;
import com.gtnewhorizons.angelica.rendering.celeritas.iris.IrisExtendedChunkVertexType;
import org.apache.logging.log4j.LogManager;
import org.embeddedt.embeddium.impl.render.chunk.RenderSectionManager;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.terrain.SimpleWorldRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sections are never drawn with a layout or shadow-list setup other than the provider's: a toggle that did not reload
 * the renderer rebuilds it before terrain setup, so no old buffer is read with the new layout.
 */
@Mixin(value = SimpleWorldRenderer.class, remap = false)
public abstract class TerrainLayoutGuardMixin {
    @Inject(method = {"setupTerrain", "setupShadowTerrain"}, at = @At("HEAD"))
    private void iriscr$matchLayout(CallbackInfo ci) {
        final IrisShaderProvider provider = IrisShaderProviderHolder.getProvider();
        final SimpleWorldRenderer<?, ?, ?, ?, ?> renderer = (SimpleWorldRenderer<?, ?, ?, ?, ?>) (Object) this;
        final RenderSectionManager sections = renderer.getRenderSectionManager();
        if (provider == null || sections == null) return;
        final boolean extended = sections.getRenderPassConfiguration().defaultSolidMaterial().pass.vertexType() instanceof IrisExtendedChunkVertexType;
        final boolean wantExtended = provider.getVertexType(ChunkMeshFormats.VANILLA_LIKE) instanceof IrisExtendedChunkVertexType;
        final boolean wantShadow = IrisShaderProviderHolder.wantsShadowRenderLists();
        if (extended != wantExtended || sections.hasShadowPass() != wantShadow) {
            LogManager.getLogger("iriscr").info("Terrain layout {} / shadow lists {} differ from Iris {} / {}; rebuilding sections",
                extended ? "iris" : "default", sections.hasShadowPass(), wantExtended ? "iris" : "default", wantShadow);
            renderer.reload();
        }
    }
}
