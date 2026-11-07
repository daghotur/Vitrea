package net.coderbot.iris.celeritas;

import com.gtnewhorizons.angelica.rendering.celeritas.BlockRenderLayer;
import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProvider;
import com.gtnewhorizons.angelica.rendering.celeritas.iris.IrisExtendedChunkVertexType;
import net.coderbot.iris.Iris;
import net.coderbot.iris.block_rendering.BlockRenderingSettings;
import net.coderbot.iris.pipeline.PipelineManager;
import net.coderbot.iris.pipeline.WorldRenderingPipeline;
import net.coderbot.iris.shadows.ShadowRenderingState;
import net.minecraft.block.Block;
import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderInterface;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchMode;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public class IrisCeleritasShaderProvider implements IrisShaderProvider {
    private static final IrisExtendedChunkVertexType EXTENDED_VERTEX_TYPE = new IrisExtendedChunkVertexType();

    private final IrisCeleritasChunkProgramOverrides overrides = new IrisCeleritasChunkProgramOverrides();
    private RenderPassConfiguration<?> renderPassConfiguration;
    private boolean warnedPulledFetch;

    /** Terrain is shaded only by a pipeline that has Celeritas programs; a loaded pack whose pipeline fell back is not. */
    @Override
    public boolean isShadersEnabled() {
        return activeTerrainPipeline() != null;
    }

    @Nullable
    private static CeleritasTerrainPipeline activeTerrainPipeline() {
        final PipelineManager manager = Iris.getPipelineManagerNullable();
        final WorldRenderingPipeline pipeline = manager != null ? manager.getPipelineNullable() : null;
        return pipeline != null ? pipeline.getCeleritasTerrainPipeline() : null;
    }

    @Override
    public boolean isShadowPass() {
        return ShadowRenderingState.areShadowsCurrentlyBeingRendered();
    }

    @Override
    public boolean hasShadowPass() {
        final CeleritasTerrainPipeline pipeline = activeTerrainPipeline();
        return pipeline != null && pipeline.hasShadowPass();
    }

    @Override
    public boolean shouldUseFaceCulling() {
        return !ShadowRenderingState.areShadowsCurrentlyBeingRendered();
    }

    @Override
    @Nullable
    public GlProgram<ChunkShaderInterface> getShaderOverride(TerrainRenderPass pass) {
        if (!isShadersEnabled() || renderPassConfiguration == null) {
            return null;
        }
        // Iris programs read the extended layout; sections in another layout keep Celeritas' matching program
        if (!(pass.vertexType() instanceof IrisExtendedChunkVertexType)) {
            return null;
        }
        if (pass.vertexFetchMode() != VertexFetchMode.ATTRIBUTES) {
            if (!warnedPulledFetch) {
                warnedPulledFetch = true;
                Iris.logger.error("Iris terrain programs need attribute fetch, but {} pulls vertex data (celeritas.preferVertexPulling)", pass);
            }
            return null;
        }
        return overrides.getProgramOverride(pass, renderPassConfiguration);
    }

    @Override
    public ChunkVertexType getVertexType(ChunkVertexType defaultType) {
        if (isShadersEnabled() && BlockRenderingSettings.INSTANCE.shouldUseExtendedVertexFormat()) {
            return EXTENDED_VERTEX_TYPE;
        }
        return defaultType;
    }

    @Override
    public void setRenderPassConfiguration(RenderPassConfiguration<?> configuration) {
        // Programs bind attributes for the layout of the configuration they were created for
        if (configuration != this.renderPassConfiguration) {
            overrides.deleteShaders();
        }
        this.renderPassConfiguration = configuration;
    }

    @Override
    @Nullable
    public Map<Block, BlockRenderLayer> getBlockTypeIds() {
        return BlockRenderingSettings.INSTANCE.getBlockTypeIds();
    }

    public void deleteShaders() {
        overrides.deleteShaders();
    }

    // A separate overrides instance, so the terrain programs in use are left alone
    public void compileTerrainPrograms(CeleritasTerrainPipeline pipeline) {
        if (pipeline == null) return;
        final IrisCeleritasChunkProgramOverrides scratch = new IrisCeleritasChunkProgramOverrides();
        try {
            scratch.createShaders(pipeline, EXTENDED_VERTEX_TYPE);
        } finally {
            scratch.deleteShaders();
        }
    }

    public IrisCeleritasChunkProgramOverrides getOverrides() {
        return overrides;
    }
}
