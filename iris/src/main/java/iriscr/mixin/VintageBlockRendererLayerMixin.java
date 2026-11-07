package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import iriscr.terrain.TerrainMeshHolder;
import org.embeddedt.embeddium.impl.model.quad.BakedQuadView;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.terrain.compile.VintageChunkBuildContext;
import org.taumc.celeritas.impl.render.terrain.compile.pipeline.VintageBlockRenderer;

/** The fast renderer keeps a shader pack's layer instead of choosing one from sprite transparency. */
@Mixin(value = VintageBlockRenderer.class, remap = false)
public abstract class VintageBlockRendererLayerMixin {
    @Shadow @Final private VintageChunkBuildContext context;

    @WrapOperation(method = "renderQuadList", at = @At(value = "INVOKE",
        target = "Lorg/embeddedt/embeddium/impl/render/chunk/compile/pipeline/BakedQuadGroupAnalyzer;chooseOptimalMaterial(ILorg/embeddedt/embeddium/impl/render/chunk/terrain/material/Material;Lorg/embeddedt/embeddium/impl/render/chunk/RenderPassConfiguration;Lorg/embeddedt/embeddium/impl/model/quad/BakedQuadView;)Lorg/embeddedt/embeddium/impl/render/chunk/terrain/material/Material;"))
    private Material iriscr$packLayer(int flags, Material material, RenderPassConfiguration<?> configuration, BakedQuadView quad, Operation<Material> original) {
        return ((TerrainMeshHolder) context).iriscr$mesh().blockOverridesLayer() ? material : original.call(flags, material, configuration, quad);
    }
}
