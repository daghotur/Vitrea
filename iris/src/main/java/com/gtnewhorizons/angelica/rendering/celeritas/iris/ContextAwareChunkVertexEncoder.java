package com.gtnewhorizons.angelica.rendering.celeritas.iris;

import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;

public interface ContextAwareChunkVertexEncoder extends ChunkVertexEncoder {

    /** Binds the build context's block description; the encoder reads it for every quad it writes. */
    void setContext(BlockRenderContext context);
}
