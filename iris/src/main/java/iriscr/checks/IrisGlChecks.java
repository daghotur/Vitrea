package iriscr.checks;

import com.gtnewhorizons.angelica.glsm.GLSMAttribStack;
import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMPrograms;
import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnewhorizons.angelica.glsm.RenderSystem;
import com.gtnewhorizons.angelica.glsm.shader.ShaderType;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.coderbot.iris.Iris;
import net.coderbot.iris.gbuffer_overrides.matching.InputAvailability;
import net.coderbot.iris.gl.shader.GlShader;
import net.coderbot.iris.gl.shader.ProgramCreator;
import net.coderbot.iris.shaderpack.StringPair;
import net.coderbot.iris.pipeline.transform.PatchShaderType;
import net.coderbot.iris.pipeline.transform.TransformPatcher;
import net.coderbot.iris.rendertarget.RenderTargetGlChecks;
import net.coderbot.iris.shaderpack.ProgramSource;
import net.coderbot.iris.shaderpack.ShaderPack;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/** Opt-in IR3 loader/GL and IR4 terrain-vertex checks against the game's real GL context, with state restored on failure. */
public final class IrisGlChecks {
    private static final Logger LOG = LogManager.getLogger("iriscr-checks");
    private static final String CORE_VERTEX = """
        #version 150
        in vec3 vaPosition;
        in vec3 vaNormal;
        in vec4 vaColor;
        in ivec2 vaUV2;
        uniform mat4 modelViewMatrix;
        uniform mat4 projectionMatrix;
        out vec4 color;
        void main() {
            vec3 pos = vaPosition + vaNormal * float(gl_VertexID % 2);
            color = vaColor * vec4(vec2(vaUV2) / 240.0, 1.0, 1.0);
            gl_Position = projectionMatrix * modelViewMatrix * vec4(pos, 1.0);
        }
        """;
    private static final String CORE_FRAGMENT = """
        #version 150
        in vec4 color;
        void main() { gl_FragData[0] = color; }
        """;

    public static int run() {
        if (GLStateManager.getMainThread() != Thread.currentThread()) {
            throw new IllegalStateException("GL checks require the GLSM render thread");
        }
        List<String> failed = new ArrayList<>();
        List<String> terrainFailed = new ArrayList<>();
        List<String> worldFailed = new ArrayList<>();
        List<String> packFailed = new ArrayList<>();
        int read = GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw = GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int program = GLSMQueries.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GLSMAttribStack.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        LOG.info("IR3 BEGIN: GL={}, GLSL={}, negotiated={}", GLSMQueries.glGetString(GL11.GL_VERSION),
            GLSMQueries.glGetString(GL20.GL_SHADING_LANGUAGE_VERSION), RenderSystem.getMaxGlslVersion());
        try {
            check(failed, "entry GL state", IrisGlChecks::noError);
            check(failed, "GLSL version detection", () -> {
                String raw = GLSMQueries.glGetString(GL20.GL_SHADING_LANGUAGE_VERSION).split(" ")[0];
                String[] parts = raw.split("\\.");
                int expected = Integer.parseInt(parts[0]) * 100 + Integer.parseInt(parts[1]);
                require(RenderSystem.getMaxGlslVersion() == expected,
                    "GLSL limit " + RenderSystem.getMaxGlslVersion() + " differs from driver " + expected);
            });
            check(failed, "pack loader, nested include, option, expression, dimension; GLSL120 link", () -> {
                ShaderPack pack = fixture();
                ProgramSource source = pack.getProgramSet("Overworld").getGbuffersTerrain().orElseThrow();
                String fragment = source.getFragmentSource().orElseThrow();
                require(!fragment.contains("#include"), "include not expanded");
                require(fragment.contains("0.25"), "changed float option absent");
                require(pack.getShaderPackOptions().getOptionSet().getStringOptions().containsKey("IR3_TINT"), "float option missing");
                require(pack.getShaderPackOptions().getOptionValues().getStringValueOrDefault("IR3_TINT").equals("0.25"), "changed option not selected");
                require(pack.getProgramSet("IR3Moon").getGbuffersBasic().isPresent(), "mapped dimension not loaded");
                var uniforms = pack.customUniforms.build(holder -> {});
                uniforms.update();
                require(uniforms.hasVariable("ir3Result"), "custom uniform expression unresolved");
                var value = new kroppeb.stareval.function.FunctionReturn();
                uniforms.getVariable("ir3Result").evaluateTo(uniforms, value);
                require(Math.abs(value.floatReturn - 10f) < 0.001f, "custom expression value " + value.floatReturn);
                Map<PatchShaderType, String> transformed = TransformPatcher.patchAttributes(
                    source.getVertexSource().orElseThrow(), null, null, null, fragment, InputAvailability.BOTH);
                int linked = link("ir3-glsl120", transformed);
                try { require(GLSMPrograms.glIsProgram(linked), "linked program absent"); }
                finally { GLSMPrograms.glDeleteProgram(linked); }
            });
            check(failed, "GLSL150 core attributes -> GLSL330 link", () -> {
                var transformed = TransformPatcher.patchAttributes(CORE_VERTEX, null, null, null, CORE_FRAGMENT, InputAvailability.BOTH);
                int linked = link("ir3-glsl150", transformed);
                try {
                    require(GLSMPrograms.glGetAttribLocation(linked, "iris_Vertex") == 0, "position location");
                    require(GLSMPrograms.glGetAttribLocation(linked, "iris_Color") == 1, "color location");
                    require(GLSMPrograms.glGetAttribLocation(linked, "iris_Normal") == 4, "normal location");
                    require(GLSMPrograms.glGetAttribLocation(linked, "vaPosition") == -1, "unmapped core input");
                    require(GLSMPrograms.glGetUniformLocation(linked, "iris_ModelViewMatrix") != -1, "modelView uniform");
                    require(GLSMPrograms.glGetUniformLocation(linked, "iris_ProjectionMatrix") != -1, "projection uniform");
                } finally { GLSMPrograms.glDeleteProgram(linked); }
            });
            check(failed, "native states, metadata, declaration order, NBT, entity/item/layer IDs", () ->
                MaterialMappingChecks.run(fixture().getIdMap()));
            check(failed, "native and modded Item light providers, empty hand and emissive blocks", MaterialMappingChecks::itemLight);
            check(failed, "render targets, draw buffers, flip, depth copy, resize, free", () ->
                RenderTargetGlChecks.run(fixture().getProgramSet("Overworld").getPackDirectives()));
            check(failed, "ColorTexture lifecycle", RenderTargetGlChecks::colorTexture);
            check(failed, "invalid shader/link rejection and valid recompile", () -> {
                boolean rejected = false;
                try {
                    new GlShader(ShaderType.VERTEX, "ir3-intentional-invalid", "#version 330 core\nvoid main() { invalid token; }");
                } catch (RuntimeException expected) {
                    rejected = true;
                    require(expected.getMessage().contains("ir3-intentional-invalid"), "compile failure omits shader name");
                    LOG.info("IR3 expected rejection: {}", expected.getMessage());
                }
                require(rejected, "invalid shader accepted");
                invalidLink();
                int valid = link("ir3-recovery", TransformPatcher.patchAttributes(
                    CORE_VERTEX, null, null, null, CORE_FRAGMENT, InputAvailability.BOTH));
                GLSMPrograms.glDeleteProgram(valid);
                require(!GLSMPrograms.glIsProgram(valid), "program not deleted");
            });
            LOG.info("IR4 BEGIN: extended terrain layout {} bytes", com.gtnewhorizons.angelica.rendering.celeritas.iris.IrisExtendedChunkVertexType.STRIDE);
            check(terrainFailed, "IR4", "extended layout offsets, alignment, attribute fetch", TerrainVertexChecks::layout);
            java.nio.ByteBuffer[] encoded = new java.nio.ByteBuffer[1];
            check(terrainFailed, "IR4", "encoder quads, neighbour memory, context invariant", () -> encoded[0] = TerrainVertexChecks.encode());
            check(terrainFailed, "IR4", "GPU attributes through Celeritas VAO and Iris terrain transform", () -> {
                require(encoded[0] != null, "encoder check produced no vertices");
                TerrainVertexChecks.gpu(encoded[0]);
            });
            if (Boolean.getBoolean("iriscr.checkIr6")) {
                LOG.info("IR6 BEGIN: native object attributes and PBR texture lifecycle");
                check(worldFailed, "IR6", "native blend profiles, shared cache and deferred overrides", NativeBlendProfileChecks::run);
                check(worldFailed, "IR6", "BufferBuilder/uploader GPU attributes, batching, sort and cache", NativeVertexChecks::run);
                check(worldFailed, "IR6", "native PBR atlas pixels, mipmaps, animation, reload and deletion", PbrTextureChecks::run);
            }
            if (Boolean.getBoolean("iriscr.checkIr7")) {
                check(packFailed, "IR7", "GLSL400 compatibility translation to native330, GPU pixel and higher-feature rejection", ShaderVersionChecks::run);
                check(packFailed, "IR7", "raw shadow depth and hardware comparison aliases, sampler state and GPU pixels", net.coderbot.iris.samplers.ShadowSamplerGlChecks::run);
            }
        } finally {
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GLSMAttribStack.glPopAttrib();
            GLSMPrograms.glUseProgram(program);
        }
        check(failed, "restored GL state", () -> {
            require(GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) == read, "read framebuffer changed");
            require(GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) == draw, "draw framebuffer changed");
            noError();
            require(!Iris.getIrisConfig().areShadersEnabled(), "diagnostic run enabled shaders");
        });
        LOG.info("IR3 END: failures={} {}", failed.size(), failed);
        LOG.info("IR4 END: failures={} {}", terrainFailed.size(), terrainFailed);
        if (Boolean.getBoolean("iriscr.checkIr6")) LOG.info("IR6 END: failures={} {}", worldFailed.size(), worldFailed);
        if (Boolean.getBoolean("iriscr.checkIr7")) LOG.info("IR7 END: failures={} {}", packFailed.size(), packFailed);
        return failed.size() + terrainFailed.size() + worldFailed.size() + packFailed.size();
    }

    private static ShaderPack fixture() throws Exception {
        Path root = Iris.getShaderpacksDirectory().resolve("iris-cr-check/shaders");
        return new ShaderPack(root, Map.of("IR3_TINT", "0.25"), List.of(new StringPair("MC_VERSION", "11202")));
    }

    private static void invalidLink() {
        GlShader vertex = null, fragment = null;
        boolean rejected = false;
        try {
            vertex = new GlShader(ShaderType.VERTEX, "ir3-link-mismatch.vsh", """
                #version 330 core
                uniform mat4 ir3Conflict;
                void main() { gl_Position = ir3Conflict * vec4(0.0, 0.0, 0.0, 1.0); }
                """);
            fragment = new GlShader(ShaderType.FRAGMENT, "ir3-link-mismatch.fsh", """
                #version 330 core
                uniform sampler2D ir3Conflict;
                out vec4 color;
                void main() { color = texture(ir3Conflict, vec2(0.5)); }
                """);
            try {
                int unexpected = ProgramCreator.create("ir3-intentional-link-mismatch", vertex, fragment);
                GLSMPrograms.glDeleteProgram(unexpected);
            } catch (RuntimeException expected) {
                rejected = true;
                require(expected.getMessage().contains("ir3-intentional-link-mismatch"), "link failure omits program name");
                LOG.info("IR3 expected link rejection: {}", expected.getMessage());
            }
        } finally {
            if (vertex != null) vertex.destroy();
            if (fragment != null) fragment.destroy();
        }
        require(rejected, "active uniform type conflict accepted");
    }

    private static int link(String name, Map<PatchShaderType, String> sources) {
        for (String source : sources.values()) {
            require(source.stripLeading().startsWith("#version 330 core"), "expected GLSL330 core: " + source.substring(0, Math.min(100, source.length())));
        }
        GlShader vertex = null, fragment = null;
        try {
            vertex = new GlShader(ShaderType.VERTEX, name + ".vsh", sources.get(PatchShaderType.VERTEX));
            fragment = new GlShader(ShaderType.FRAGMENT, name + ".fsh", sources.get(PatchShaderType.FRAGMENT));
            return ProgramCreator.create(name, vertex, fragment);
        } finally {
            if (vertex != null) vertex.destroy();
            if (fragment != null) fragment.destroy();
        }
    }

    private static void check(List<String> failed, String name, Checked action) {
        check(failed, "IR3", name, action);
    }

    private static void check(List<String> failed, String stage, String name, Checked action) {
        try {
            action.run(); noError(); LOG.info("{} PASS: {}", stage, name);
        } catch (Exception | AssertionError error) {
            failed.add(name); LOG.error(stage + " FAIL: " + name, error);
        }
    }

    public static void noError() {
        int error = GLSMQueries.glGetError();
        require(error == GL11.GL_NO_ERROR, "GL error 0x" + Integer.toHexString(error));
    }
    public static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
    @FunctionalInterface private interface Checked { void run() throws Exception; }
    private IrisGlChecks() {}
}
