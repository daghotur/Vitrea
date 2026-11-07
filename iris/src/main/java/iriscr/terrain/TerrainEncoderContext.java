package iriscr.terrain;

import com.gtnewhorizons.angelica.rendering.celeritas.iris.BlockRenderContext;

/** Implemented on ChunkBuildBuffers: the block context its lazily created Iris encoders read. */
public interface TerrainEncoderContext {
    void iriscr$setBlockContext(BlockRenderContext context);
}
