package com.gtnewhorizons.angelica.rendering.celeritas.iris;

import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttribute;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttributeFormat;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexLayout;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchGenerator;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchMode;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class IrisExtendedChunkVertexType implements ChunkVertexType {
    public static final ChunkVertexType BASE_TYPE = ChunkMeshFormats.VANILLA_LIKE;
    public static final int STRIDE = 48;

    /** VanillaLike attributes at their own offsets; the a_RdhFactor word is reused for Iris data. */
    private static final List<GlVertexAttribute> BASE_ATTRIBUTES = ChunkVertexLayout.requireAttributes(BASE_TYPE.getLayout()).getAttributes().stream()
        .filter(a -> !a.getName().equals("a_RdhFactor")).collect(Collectors.toList());

    public static final GlVertexFormat VERTEX_FORMAT = GlVertexFormat.builder(STRIDE)
        .addElements(BASE_ATTRIBUTES)
        .addElement("mc_midTexCoord", GlVertexFormat.NEXT_ALIGNED_POINTER, GlVertexAttributeFormat.UNSIGNED_SHORT, 2, false, false)
        .addElement("at_tangent", GlVertexFormat.NEXT_ALIGNED_POINTER, GlVertexAttributeFormat.BYTE, 4, true, false)
        .addElement("iris_Normal", GlVertexFormat.NEXT_ALIGNED_POINTER, GlVertexAttributeFormat.BYTE, 3, true, false)
        .addElement("mc_Entity", GlVertexFormat.NEXT_ALIGNED_POINTER, GlVertexAttributeFormat.UNSIGNED_INT, 1, false, true)
        .addElement("at_midBlock", GlVertexFormat.NEXT_ALIGNED_POINTER, GlVertexAttributeFormat.BYTE, 4, false, false)
        .build();

    private static final ChunkVertexLayout LAYOUT = ChunkVertexLayout.of(VERTEX_FORMAT);

    private static final int TEXTURE_MAX_VALUE = 32768;
    public static final float MID_TEX_SCALE = 1.0f / TEXTURE_MAX_VALUE;

    /** Pack UV as two unsigned shorts: low=u, high=v. */
    public static int encodeMidTexture(float u, float v) {
        return ((Math.round(u * TEXTURE_MAX_VALUE) & 0xFFFF)) |
               ((Math.round(v * TEXTURE_MAX_VALUE) & 0xFFFF) << 16);
    }

    /**
     * The generated vertex-fetch import of Celeritas' chunk_vertex.glsl for Iris terrain programs. It declares only the
     * base attributes: the Iris transformer declares iris_Normal, mc_Entity and mc_midTexCoord, the pack itself
     * at_tangent and at_midBlock.
     */
    public static Map<String, String> terrainHeaderSources() {
        final GlVertexFormat base = GlVertexFormat.builder(STRIDE).addElements(BASE_ATTRIBUTES).build();
        return VertexFetchGenerator.sources(ChunkVertexLayout.of(base), 4, VertexFetchMode.ATTRIBUTES, false);
    }

    @Override
    public ChunkVertexEncoder createEncoder() {
        return new IrisExtendedChunkVertexEncoder();
    }

    @Override
    public float getPositionScale() {
        return BASE_TYPE.getPositionScale();
    }

    @Override
    public float getPositionOffset() {
        return BASE_TYPE.getPositionOffset();
    }

    @Override
    public float getTextureScale() {
        return BASE_TYPE.getTextureScale();
    }

    @Override
    public ChunkVertexLayout getLayout() {
        return LAYOUT;
    }
}
