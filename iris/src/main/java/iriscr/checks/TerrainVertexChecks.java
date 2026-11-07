package iriscr.checks;

import static iriscr.checks.IrisGlChecks.require;

import com.gtnewhorizon.gtnhlib.bytebuf.MemoryUtilities;
import com.gtnewhorizons.angelica.glsm.GLSMEnable;
import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMPrograms;
import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.glsm.GLSMVertexInput;
import com.gtnewhorizons.angelica.glsm.GLSMBuffers;
import com.gtnewhorizons.angelica.glsm.texture.InternalTextureFormat;
import com.gtnewhorizons.angelica.glsm.texture.PixelFormat;
import com.gtnewhorizons.angelica.glsm.texture.PixelType;
import com.gtnewhorizons.angelica.rendering.celeritas.iris.BlockRenderContext;
import com.gtnewhorizons.angelica.rendering.celeritas.iris.ContextAwareChunkVertexEncoder;
import com.gtnewhorizons.angelica.rendering.celeritas.iris.IrisExtendedChunkVertexType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.coderbot.iris.celeritas.IrisCeleritasChunkProgramOverrides;
import net.coderbot.iris.gl.framebuffer.GlFramebuffer;
import net.coderbot.iris.pipeline.transform.PatchShaderType;
import net.coderbot.iris.pipeline.transform.TransformPatcher;
import net.coderbot.iris.rendertarget.RenderTarget;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.array.GlVertexArray;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttribute;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttributeFormat;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.gl.shader.GlShader;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.gl.tessellation.GlVertexArrayTessellation;
import org.embeddedt.embeddium.impl.gl.tessellation.TessellationBinding;
import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.QuadPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.parameters.AlphaCutoffParameter;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexLayout;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.VertexFetchMode;
import org.lwjgl.BufferUtils;
import org.taumc.celeritas.lwjgl.LWJGLServiceProvider;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * Opt-in IR4 checks of the extended terrain layout: offsets, the real encoder's writes between guard bytes, and the
 * attribute values the GPU reads through Celeritas' vertex array binding and a real Iris-transformed terrain program.
 */
public final class TerrainVertexChecks {
    private static final Logger LOG = LogManager.getLogger("iriscr-checks");
    private static final int STRIDE = IrisExtendedChunkVertexType.STRIDE;
    private static final int QUAD = STRIDE * 4;
    private static final byte GUARD = (byte) 0xA5;
    /** local x, y, z, ID, render type, light value, block light, sky light, ABGR color; then x, y, z, u, v per vertex */
    private static final Object[][] QUADS = {
        {0, 0, 0, 7, 0, 0, 240, 96, 0xFF406080, new float[][]{
            {0, 1, 0, 0.25f, 0.5f}, {0, 1, 1, 0.25f, 0.75f}, {1, 1, 1, 0.5f, 0.75f}, {1, 1, 0, 0.5f, 0.5f}}},
        {2, 0, 0, 4095, 1, 15, 16, 240, 0x80FF2010, new float[][]{
            {3, 1, 0, 0.0625f, 0.125f}, {3, 0, 0, 0.0625f, 0.1875f}, {2, 0, 0, 0.125f, 0.1875f}, {2, 1, 0, 0.125f, 0.125f}}},
    };
    private static final float[][] NORMALS = {{0, 1, 0}, {0, 0, -1}};
    /** packed local section index (x << 5 | z << 2 | y) and the draw translation the header decodes from it */
    private static final int SECTION_INDEX = (2 << 5) | (3 << 2) | 1;
    private static final float[] DRAW_TRANSLATION = {32, 16, 48};

    private static final String VERTEX = """
        #version 120
        attribute vec4 mc_Entity;
        attribute vec4 at_tangent;
        attribute vec4 at_midBlock;
        attribute vec2 mc_midTexCoord;
        varying vec4 ir4Entity;
        varying vec4 ir4Tangent;
        varying vec4 ir4MidBlock;
        varying vec4 ir4Uv;
        varying vec4 ir4NormalLight;
        varying vec4 ir4LightPos;
        varying vec4 ir4Color;
        void main() {
            ir4Entity = mc_Entity;
            ir4Tangent = at_tangent;
            ir4MidBlock = at_midBlock;
            ir4Uv = vec4(mc_midTexCoord, gl_MultiTexCoord0.xy);
            ir4NormalLight = vec4(gl_Normal, gl_MultiTexCoord1.x);
            ir4LightPos = vec4(gl_MultiTexCoord1.y, gl_Vertex.xyz);
            ir4Color = gl_Color;
            gl_Position = ftransform();
        }
        """;
    private static final String FRAGMENT = """
        #version 120
        varying vec4 ir4Entity;
        varying vec4 ir4Tangent;
        varying vec4 ir4MidBlock;
        varying vec4 ir4Uv;
        varying vec4 ir4NormalLight;
        varying vec4 ir4LightPos;
        varying vec4 ir4Color;
        void main() {
            gl_FragData[0] = ir4Entity;
            gl_FragData[1] = ir4Tangent;
            gl_FragData[2] = ir4MidBlock;
            gl_FragData[3] = ir4Uv;
            gl_FragData[4] = ir4NormalLight;
            gl_FragData[5] = ir4LightPos;
            gl_FragData[6] = ir4Color;
        }
        """;

    public static void layout() {
        String[][] expected = {
            {"a_PosId", "0", "FLOAT", "3"}, {"a_Color", "12", "UNSIGNED_BYTE", "4"}, {"a_TexCoord", "16", "FLOAT", "2"},
            {"a_LightCoord", "24", "UNSIGNED_INT", "1"}, {"mc_midTexCoord", "28", "UNSIGNED_SHORT", "2"},
            {"at_tangent", "32", "BYTE", "4"}, {"iris_Normal", "36", "BYTE", "3"}, {"mc_Entity", "40", "UNSIGNED_INT", "1"},
            {"at_midBlock", "44", "BYTE", "4"}};
        Map<String, GlVertexAttributeFormat> formats = Map.of("FLOAT", GlVertexAttributeFormat.FLOAT,
            "UNSIGNED_BYTE", GlVertexAttributeFormat.UNSIGNED_BYTE, "UNSIGNED_INT", GlVertexAttributeFormat.UNSIGNED_INT,
            "UNSIGNED_SHORT", GlVertexAttributeFormat.UNSIGNED_SHORT, "BYTE", GlVertexAttributeFormat.BYTE);
        List<GlVertexAttribute> attributes = new ArrayList<>(IrisExtendedChunkVertexType.VERTEX_FORMAT.getAttributes());
        require(attributes.size() == expected.length, "attribute count " + attributes.size());
        StringBuilder found = new StringBuilder();
        for (int i = 0; i < expected.length; i++) {
            GlVertexAttribute a = attributes.get(i);
            found.append(a.getName()).append('@').append(a.getPointer()).append(' ');
            require(a.getName().equals(expected[i][0]) && a.getPointer() == Integer.parseInt(expected[i][1])
                && a.getFormat().equals(formats.get(expected[i][2])) && a.getCount() == Integer.parseInt(expected[i][3])
                && a.getStride() == STRIDE, "attribute " + i + " is " + a.getName() + "@" + a.getPointer());
        }
        require(IrisExtendedChunkVertexType.VERTEX_FORMAT.getStride() == STRIDE, "stride");
        ChunkVertexLayout layout = new IrisExtendedChunkVertexType().getLayout();
        require(layout.header() == null && layout.bytesPerPrimitive(QuadPrimitiveType.TRIANGULATED) == QUAD, "bytes per quad");
        TerrainRenderPass pass = pass();
        require(pass.vertexFetchMode() == VertexFetchMode.ATTRIBUTES, "fetch mode " + pass.vertexFetchMode());
        LOG.info("IR4 layout: {}stride={} quad={} fetch={}", found, STRIDE, QUAD, pass.vertexFetchMode());
    }

    /** Writes both fixture quads between guard bytes and decodes every field from memory. */
    public static ByteBuffer encode() {
        Material material = new Material(pass(), AlphaCutoffParameter.ONE_TENTH, true);
        ContextAwareChunkVertexEncoder encoder = (ContextAwareChunkVertexEncoder) new IrisExtendedChunkVertexType().createEncoder();
        ByteBuffer memory = ByteBuffer.allocateDirect(QUAD * 4).order(ByteOrder.nativeOrder());
        for (int i = 0; i < memory.capacity(); i++) memory.put(i, GUARD);
        long base = MemoryUtilities.memAddress(memory);
        rejects(IllegalStateException.class, () -> encoder.writePrimitive(base, material, vertices(0), SECTION_INDEX), "write without context");

        BlockRenderContext context = new BlockRenderContext();
        encoder.setContext(context);
        rejects(IllegalStateException.class, () -> encoder.writePrimitive(base, material, vertices(0), SECTION_INDEX), "write before arming");
        long next = base + QUAD;
        for (int q = 0; q < QUADS.length; q++) {
            Object[] f = QUADS[q];
            context.set((int) f[0], (int) f[1], (int) f[2], (int) f[3], (int) f[4], (int) f[5]);
            long end = encoder.writePrimitive(next, material, vertices(q), SECTION_INDEX);
            require(end == next + QUAD, "returned pointer " + (end - next));
            next = end;
        }
        context.reset();
        rejects(IllegalStateException.class, () -> encoder.writePrimitive(base + QUAD * 3L, material, vertices(1), SECTION_INDEX), "stale context after reset");
        rejects(IllegalArgumentException.class, () -> encoder.writePrimitive(base, material, new ChunkVertexEncoder.Vertex[3], SECTION_INDEX), "triangle");
        for (int i = 0; i < QUAD; i++) require(memory.get(i) == GUARD && memory.get(QUAD * 3 + i) == GUARD, "guard byte " + i + " changed");

        int drawParameters = (SECTION_INDEX << 8) | (material.bits() & 0xFF);
        for (int q = 0; q < QUADS.length; q++) {
            Object[] f = QUADS[q];
            float[][] v = (float[][]) f[9];
            float midU = 0, midV = 0;
            for (float[] vertex : v) { midU += vertex[3] / 4; midV += vertex[4] / 4; }
            for (int i = 0; i < 4; i++) {
                int at = QUAD * (q + 1) + STRIDE * i;
                String label = "quad " + q + " vertex " + i;
                require(memory.getFloat(at) == v[i][0] && memory.getFloat(at + 4) == v[i][1] && memory.getFloat(at + 8) == v[i][2], label + " position");
                require(memory.getInt(at + 12) == (int) f[8], label + " color");
                require(memory.getFloat(at + 16) == v[i][3] && memory.getFloat(at + 20) == v[i][4], label + " uv");
                int light = memory.getInt(at + 24);
                require((light & 0xFFFF) == drawParameters && (light >>> 16) == ((int) f[6] | (int) f[7] << 8), label + " light/draw " + Integer.toHexString(light));
                int midUv = memory.getInt(at + 28);
                require((midUv & 0xFFFF) == Math.round(midU * 32768) && (midUv >>> 16) == Math.round(midV * 32768), label + " midUV " + Integer.toHexString(midUv));
                for (int c = 0; c < 3; c++) {
                    require(memory.get(at + 36 + c) == (byte) (NORMALS[q][c] * 127), label + " normal " + c);
                    int mid = (int) (((c == 0 ? (int) f[0] : c == 1 ? (int) f[1] : (int) f[2]) + 0.5f - v[i][c]) * 64);
                    require(memory.get(at + 44 + c) == (byte) mid, label + " midBlock " + c + " " + memory.get(at + 44 + c));
                }
                float[] t = tangent(memory, at);
                float length = (float) Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
                float dot = t[0] * NORMALS[q][0] + t[1] * NORMALS[q][1] + t[2] * NORMALS[q][2];
                require(Math.abs(length - 1) < 0.02f && Math.abs(dot) < 0.02f && Math.abs(Math.abs(t[3]) - 1) < 0.02f,
                    label + " tangent " + t[0] + "," + t[1] + "," + t[2] + "," + t[3]);
                require(memory.getInt(at + 40) == (((int) f[3] + 1) << 1 | (int) f[4]), label + " mc_Entity " + memory.getInt(at + 40));
                require(memory.get(at + 47) == (byte) (int) f[5], label + " light value");
            }
        }
        LOG.info("IR4 encoder: two quads at +{}..+{} of {} bytes, guards intact, draw parameters 0x{}", QUAD, QUAD * 3,
            memory.capacity(), Integer.toHexString(drawParameters));
        return memory;
    }

    /** Draws the encoded vertices as points through the real VAO binding and Iris terrain transform, then reads them back. */
    public static void gpu(ByteBuffer memory) {
        require(GLSMQueries.glGetInteger(GL20.GL_MAX_DRAW_BUFFERS) >= 7, "fewer than 7 draw buffers");
        int previousArray = GLSMQueries.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousBuffer = GLSMQueries.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        boolean programPointSize = GLSMEnable.glIsEnabled(0x8642);
        Map<PatchShaderType, String> sources = TransformPatcher.patchCeleritasTerrain(VERTEX, null, FRAGMENT);
        String vertexSource = sources.get(PatchShaderType.VERTEX);
        require(vertexSource.stripLeading().startsWith("#version 330 core"), "terrain vertex not GLSL330 core");
        require(vertexSource.contains("in vec3 a_PosId;") && vertexSource.contains("in uint a_LightCoord;")
            && vertexSource.contains("void _vert_fetch()") && !vertexSource.contains("#import"), "generated vertex fetch header absent");
        // chunk_vertex.glsl still names a_RdhFactor behind #ifdef VERT_HAS_a_RdhFactor; only a declaration is wrong
        require(!vertexSource.contains("#define VERT_HAS_a_RdhFactor") && !vertexSource.contains("in vec4 a_RdhFactor;"),
            "header declares the replaced a_RdhFactor");

        List<RenderTarget> targets = new ArrayList<>();
        GlFramebuffer framebuffer = new GlFramebuffer();
        GlShader vertex = null, fragment = null;
        GlProgram<Object> program = null;
        GlMutableBuffer buffer = null, indices = null;
        GlVertexArrayTessellation tessellation = null;
        // Celeritas' device only accepts commands inside managed code, as its world-render hooks enter it
        RenderDevice.enterManagedCode();
        CommandList commandList = null;
        try {
            commandList = RenderDevice.INSTANCE.createCommandList();
            vertex = new GlShader(ShaderType.VERTEX, "iris:ir4-attributes.vsh", vertexSource);
            fragment = new GlShader(ShaderType.FRAGMENT, "iris:ir4-attributes.fsh", sources.get(PatchShaderType.FRAGMENT));
            GlProgram.Builder builder = GlProgram.builder("iris:ir4-attributes").attachShader(vertex).attachShader(fragment);
            program = IrisCeleritasChunkProgramOverrides.bindLayoutAttributes(builder, new IrisExtendedChunkVertexType()).link(context -> Boolean.TRUE);
            int handle = program.handle();
            int index = 0;
            for (GlVertexAttribute attribute : IrisExtendedChunkVertexType.VERTEX_FORMAT.getAttributes()) {
                int location = GLSMPrograms.glGetAttribLocation(handle, attribute.getName());
                require(location == index, attribute.getName() + " location " + location + ", layout index " + index);
                index++;
            }

            int[] drawBuffers = new int[7];
            for (int i = 0; i < 7; i++) {
                RenderTarget target = RenderTarget.builder().setDimensions(4, 4).setInternalFormat(InternalTextureFormat.RGBA32F)
                    .setPixelFormat(PixelFormat.RGBA).setPixelType(PixelType.FLOAT).build();
                targets.add(target);
                framebuffer.addColorAttachment(i, target.getMainTexture());
                drawBuffers[i] = i;
            }
            framebuffer.drawBuffers(drawBuffers);
            require(framebuffer.isComplete(), "readback framebuffer incomplete");
            framebuffer.bind();
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            if (programPointSize) GLSMEnable.glDisable(0x8642);
            GL11.glColorMask(true, true, true, true);
            GL11.glViewport(0, 0, 4, 4);
            GL11.glPointSize(1.0f);
            GL11.glClearColor(-7, -7, -7, -7);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);

            program.bind();
            FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
            // x and y + 2z address the 4x4 target, one pixel centre per fixture vertex
            matrix.put(new float[]{0.5f, 0, 0, 0, 0, 0.5f, 0, 0, 0, 1, 0, 0, -0.75f, -0.75f, 0, 1}).flip();
            GLSMPrograms.glUniformMatrix4(GLSMPrograms.glGetUniformLocation(handle, "iris_ProjectionMatrix"), false, matrix);
            matrix.clear();
            matrix.put(new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}).flip();
            GLSMPrograms.glUniformMatrix4(GLSMPrograms.glGetUniformLocation(handle, "iris_ModelViewMatrix"), false, matrix);
            GLSMPrograms.glUniform4f(GLSMPrograms.glGetUniformLocation(handle, "iris_ColorModulator"), 1, 1, 1, 1);
            GLSMPrograms.glUniform3f(GLSMPrograms.glGetUniformLocation(handle, "u_RegionOffset"),
                -DRAW_TRANSLATION[0], -DRAW_TRANSLATION[1], -DRAW_TRANSLATION[2]);
            GLSMPrograms.glUniform1i(GLSMPrograms.glGetUniformLocation(handle, "iris_currentAlphaFunc"), 7);

            ByteBuffer vertices = memory.duplicate();
            vertices.position(QUAD).limit(QUAD * (1 + QUADS.length));
            vertices = vertices.slice();
            buffer = commandList.createMutableBuffer();
            commandList.uploadData(buffer, vertices, GlBufferUsage.STATIC_DRAW);
            int count = 4 * QUADS.length;
            ByteBuffer elements = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder());
            for (int i = 0; i < count; i++) elements.putInt(i * 4, i);
            indices = commandList.createMutableBuffer();
            commandList.uploadData(indices, elements, GlBufferUsage.STATIC_DRAW);
            tessellation = new GlVertexArrayTessellation(new GlVertexArray(), new TessellationBinding[]{
                TessellationBinding.forVertexBuffer(buffer, IrisExtendedChunkVertexType.VERTEX_FORMAT), TessellationBinding.forElementBuffer(indices)});
            tessellation.init(commandList);
            tessellation.bind(commandList);
            // The multi-draw entry Celeritas' batches use; GLSM refreshes compat matrix uniforms only on other draws
            ByteBuffer command = ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder());
            command.putInt(0, count).putLong(8, 0L).putInt(16, 0);
            long address = MemoryUtilities.memAddress(command);
            LWJGLServiceProvider.LWJGL.glMultiDrawElementsBaseVertex(GL11.GL_POINTS, address, GL11.GL_UNSIGNED_INT, address + 8, 1, address + 16);
            tessellation.unbind(commandList);
            program.unbind();
            IrisGlChecks.noError();

            float[][] read = new float[7][];
            for (int i = 0; i < 7; i++) {
                FloatBuffer pixels = BufferUtils.createFloatBuffer(64);
                framebuffer.readBuffer(i);
                GLSMFramebuffer.glReadPixels(0, 0, 4, 4, GL11.GL_RGBA, GL11.GL_FLOAT, pixels);
                read[i] = new float[64];
                pixels.get(read[i]);
            }
            compare(memory, read);
        } finally {
            if (tessellation != null) tessellation.delete(commandList);
            if (buffer != null) commandList.deleteBuffer(buffer);
            if (indices != null) commandList.deleteBuffer(indices);
            if (commandList != null) commandList.flush();
            RenderDevice.exitManagedCode();
            GLSMVertexInput.glBindVertexArray(previousArray);
            GLSMBuffers.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousBuffer);
            if (programPointSize) GLSMEnable.glEnable(0x8642);
            if (program != null) program.delete();
            if (vertex != null) vertex.delete();
            if (fragment != null) fragment.delete();
            framebuffer.destroy();
            for (RenderTarget target : targets) target.destroy();
        }
        require(GLSMQueries.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING) == previousArray, "vertex array binding changed");
    }

    private static void compare(ByteBuffer memory, float[][] read) {
        boolean[] covered = new boolean[16];
        for (int q = 0; q < QUADS.length; q++) {
            Object[] f = QUADS[q];
            float[][] v = (float[][]) f[9];
            for (int i = 0; i < 4; i++) {
                int px = (int) v[i][0], py = (int) (v[i][1] + 2 * v[i][2]);
                int pixel = py * 4 + px;
                covered[pixel] = true;
                int at = QUAD * (q + 1) + STRIDE * i;
                String label = "GPU quad " + q + " vertex " + i + " pixel " + px + "," + py;
                float[] t = tangent(memory, at);
                int midUv = memory.getInt(at + 28);
                float[][] expected = {
                    {(int) f[3], (int) f[4], 0, 1},
                    t,
                    {memory.get(at + 44), memory.get(at + 45), memory.get(at + 46), memory.get(at + 47)},
                    {(midUv & 0xFFFF) / 32768f, (midUv >>> 16) / 32768f, v[i][3], v[i][4]},
                    {NORMALS[q][0], NORMALS[q][1], NORMALS[q][2], (int) f[6]},
                    {(int) f[7], v[i][0], v[i][1], v[i][2]},
                    {((int) f[8] & 0xFF) / 255f, ((int) f[8] >>> 8 & 0xFF) / 255f, ((int) f[8] >>> 16 & 0xFF) / 255f, ((int) f[8] >>> 24) / 255f}};
                for (int a = 0; a < 7; a++) {
                    for (int c = 0; c < 4; c++) {
                        float got = read[a][pixel * 4 + c];
                        // GL 4.2 changed signed normalized conversion; a 3.3 context may use either rule
                        boolean snorm = a == 1 || (a == 4 && c < 3);
                        byte raw = memory.get(at + (a == 1 ? 32 : 36) + c);
                        boolean match = Math.abs(got - expected[a][c]) < 1e-5f || (snorm && Math.abs(got - (2 * raw + 1) / 255f) < 1e-5f);
                        require(match, label + " output " + a + "." + c + " = " + got + ", expected " + expected[a][c]);
                    }
                }
            }
        }
        for (int pixel = 0; pixel < 16; pixel++) {
            if (!covered[pixel]) require(read[0][pixel * 4] == -7, "point drawn outside its pixel at " + pixel);
        }
        LOG.info("IR4 GPU attributes: 8 points, 7 RGBA32F outputs, IDs 7/4095, render types 0/1, normals +Y/-Z, light values 0/15 match");
    }

    /** at_tangent as SNORM fetch decodes it */
    private static float[] tangent(ByteBuffer memory, int at) {
        float[] t = new float[4];
        for (int c = 0; c < 4; c++) t[c] = Math.max(memory.get(at + 32 + c) / 127f, -1f);
        return t;
    }

    private static ChunkVertexEncoder.Vertex[] vertices(int q) {
        Object[] f = QUADS[q];
        ChunkVertexEncoder.Vertex[] out = ChunkVertexEncoder.Vertex.uninitializedQuad();
        float[][] v = (float[][]) f[9];
        for (int i = 0; i < 4; i++) {
            out[i].x = v[i][0]; out[i].y = v[i][1]; out[i].z = v[i][2];
            out[i].u = v[i][3]; out[i].v = v[i][4];
            out[i].color = (int) f[8];
            out[i].light = (int) f[6] | (int) f[7] << 16;
        }
        return out;
    }

    private static TerrainRenderPass pass() {
        // shaped like forge122's cutout_mipped pass, whose materials carry an alpha cutoff
        return TerrainRenderPass.builder().name("ir4-check").pipelineState(TerrainRenderPass.PipelineState.DEFAULT).fragmentDiscard(true)
            .vertexType(new IrisExtendedChunkVertexType()).primitiveType(QuadPrimitiveType.TRIANGULATED).build();
    }

    private static void rejects(Class<? extends RuntimeException> type, Runnable action, String label) {
        try {
            action.run();
        } catch (RuntimeException expected) {
            require(type.isInstance(expected), label + " threw " + expected);
            return;
        }
        throw new AssertionError(label + " accepted");
    }

    private TerrainVertexChecks() {}
}
