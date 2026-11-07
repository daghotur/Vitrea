package com.gtnewhorizons.angelica.rendering.celeritas.iris;

import static com.gtnewhorizon.gtnhlib.bytebuf.MemoryUtilities.*;
import static com.gtnewhorizons.angelica.rendering.celeritas.iris.IrisExtendedChunkVertexType.STRIDE;
import static com.gtnewhorizons.angelica.rendering.celeritas.iris.IrisExtendedChunkVertexType.encodeMidTexture;

import net.coderbot.iris.vertices.ExtendedDataHelper;
import net.coderbot.iris.vertices.NormalHelper;
import net.coderbot.iris.vertices.NormI8;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.VanillaLikeChunkVertex;
import org.joml.Vector3f;

public class IrisExtendedChunkVertexEncoder implements ContextAwareChunkVertexEncoder {
    // Offsets derived from format definition
    private static final int MID_TEX_OFFSET = IrisExtendedChunkVertexType.VERTEX_FORMAT.getAttribute("mc_midTexCoord").getPointer();
    private static final int TANGENT_OFFSET = IrisExtendedChunkVertexType.VERTEX_FORMAT.getAttribute("at_tangent").getPointer();
    private static final int NORMAL_OFFSET = IrisExtendedChunkVertexType.VERTEX_FORMAT.getAttribute("iris_Normal").getPointer();
    private static final int MC_ENTITY_OFFSET = IrisExtendedChunkVertexType.VERTEX_FORMAT.getAttribute("mc_Entity").getPointer();
    private static final int MID_BLOCK_OFFSET = IrisExtendedChunkVertexType.VERTEX_FORMAT.getAttribute("at_midBlock").getPointer();

    private final CeleritasQuadView quad = new CeleritasQuadView();
    private final Vector3f normal = new Vector3f();
    private BlockRenderContext context;

    @Override
    public void setContext(BlockRenderContext context) {
        this.context = context;
    }

    @Override
    public boolean supportsBilinearCorrection() {
        return false;
    }

    @Override
    public long writePrimitive(long ptr, Material material, Vertex[] vertices, int sectionIndex) {
        if (vertices.length != 4) throw new IllegalArgumentException("Iris terrain encoder requires a quad, got " + vertices.length + " vertices");
        final BlockRenderContext ctx = context;
        if (ctx == null || !ctx.isArmed()) throw new IllegalStateException("Iris terrain quad written without its block context");

        // Per-vertex: base attributes, mc_Entity (packed blockId + renderType), midBlock, lightValue
        final int entity = ((ctx.blockId + 1) << 1) | (ctx.renderType & 1);
        float uSum = 0, vSum = 0;
        long vertexPtr = ptr;
        for (Vertex vertex : vertices) {
            VanillaLikeChunkVertex.writeVertexWithoutRdhFactor(vertexPtr, material, vertex, sectionIndex);
            memPutInt(vertexPtr + MC_ENTITY_OFFSET, entity);
            memPutInt(vertexPtr + MID_BLOCK_OFFSET, ExtendedDataHelper.computeMidBlock(vertex.x, vertex.y, vertex.z, ctx.localPosX, ctx.localPosY, ctx.localPosZ));
            memPutByte(vertexPtr + MID_BLOCK_OFFSET + 3, ctx.lightValue);
            uSum += vertex.u;
            vSum += vertex.v;
            vertexPtr += STRIDE;
        }

        // Per-quad, computed from the written positions/UVs: midTexCoord, normal, tangent
        final int midUV = encodeMidTexture(uSum * 0.25f, vSum * 0.25f);
        quad.setup(ptr + STRIDE * 3L, STRIDE);
        NormalHelper.computeFaceNormal(normal, quad);
        final int packedNormal = NormI8.pack(normal);
        final int tangent = NormalHelper.computeTangent(normal.x, normal.y, normal.z, quad);

        for (long vertexStart = ptr; vertexStart < vertexPtr; vertexStart += STRIDE) {
            memPutInt(vertexStart + MID_TEX_OFFSET, midUV);
            memPutInt(vertexStart + NORMAL_OFFSET, packedNormal);
            memPutInt(vertexStart + TANGENT_OFFSET, tangent);
        }

        return vertexPtr;
    }

}
