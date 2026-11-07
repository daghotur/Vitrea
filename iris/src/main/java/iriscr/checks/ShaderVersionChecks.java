package iriscr.checks;

import static iriscr.checks.IrisGlChecks.require;

import com.gtnewhorizons.angelica.glsm.GLSMAttribStack;
import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMPrograms;
import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.glsm.RenderSystem;
import com.gtnewhorizons.angelica.glsm.shader.ShaderType;
import com.gtnewhorizons.angelica.glsm.texture.InternalTextureFormat;
import com.gtnewhorizons.angelica.glsm.texture.PixelFormat;
import com.gtnewhorizons.angelica.glsm.texture.PixelType;
import java.nio.FloatBuffer;
import java.util.Map;
import net.coderbot.iris.gbuffer_overrides.matching.InputAvailability;
import net.coderbot.iris.gl.framebuffer.GlFramebuffer;
import net.coderbot.iris.gl.shader.GlShader;
import net.coderbot.iris.gl.shader.ProgramCreator;
import net.coderbot.iris.pipeline.transform.PatchShaderType;
import net.coderbot.iris.pipeline.transform.TransformPatcher;
import net.coderbot.iris.rendertarget.RenderTarget;
import net.coderbot.iris.shaderpack.texture.TextureStage;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Native 330 transform, compiler, link, and pixel checks for 400 compatibility shaders. */
public final class ShaderVersionChecks {
    private static final String VERTEX = """
        #version 400 compatibility
        varying vec4 testColor;
        void main() { gl_Position = gl_Vertex; testColor = gl_Color; }
        """;
    private static final String FRAGMENT = """
        #version 400 compatibility
        varying vec4 testColor;
        void main() { gl_FragColor = testColor * vec4(0.5, 1.0, 2.0, 1.0); }
        """;

    public static void run() {
        require(RenderSystem.getMaxGlslVersion() == 330, "version check requires a GLSL 330 context");
        rejects(() -> patch(VERTEX.replace("400 compatibility", "400 core"), FRAGMENT), "requires GLSL 400");
        rejects(() -> patch(VERTEX.replace("void main()", "double probe; void main()"), FRAGMENT), "double");
        rejects(() -> patch(VERTEX.replace("void main()", "uniform sampler2D probeSampler; void main()")
            .replace("gl_Position = gl_Vertex;", "gl_Position = gl_Vertex + textureGather(probeSampler, vec2(0.0));"), FRAGMENT), "textureGather");
        rejects(() -> TransformPatcher.patchAttributes(VERTEX, null,
            "#version 400 compatibility\nvoid main() {}", null, FRAGMENT, InputAvailability.BOTH), "TESS_CONTROL");
        rejects(() -> TransformPatcher.patchAttributes(VERTEX, null, null,
            "#version 400 compatibility\nvoid main() {}", FRAGMENT, InputAvailability.BOTH), "TESS_EVAL");
        rejects(() -> TransformPatcher.patchCompute("ir7-version", "#version 430\nvoid main() {}", TextureStage.COMPOSITE_AND_FINAL, null), "requires GLSL 430");
        render();
    }

    private static Map<PatchShaderType, String> patch(String vertex, String fragment) {
        return TransformPatcher.patchAttributes(vertex, null, null, null, fragment, InputAvailability.BOTH);
    }

    private static void rejects(Runnable action, String reason) {
        try {
            action.run();
        } catch (RuntimeException expected) {
            require(expected.getMessage() != null && expected.getMessage().contains(reason),
                "unexpected rejection, expected " + reason + ": " + expected);
            return;
        }
        throw new AssertionError("shader accepted despite " + reason);
    }

    private static void render() {
        Map<PatchShaderType, String> sources = patch(VERTEX, FRAGMENT);
        for (String source : sources.values()) {
            require(source.stripLeading().startsWith("#version 330 core"), "fallback did not emit GLSL 330 core");
        }
        int read = GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw = GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousProgram = GLSMPrograms.getActiveProgram();
        GLSMAttribStack.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GLSMAttribStack.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        GlFramebuffer framebuffer = new GlFramebuffer();
        RenderTarget target = null;
        GlShader vertex = null, fragment = null;
        int program = 0;
        try {
            vertex = new GlShader(ShaderType.VERTEX, "ir7-version.vsh", sources.get(PatchShaderType.VERTEX));
            fragment = new GlShader(ShaderType.FRAGMENT, "ir7-version.fsh", sources.get(PatchShaderType.FRAGMENT));
            program = ProgramCreator.create("ir7-version", vertex, fragment);
            target = RenderTarget.builder().setDimensions(4, 4).setInternalFormat(InternalTextureFormat.RGBA32F)
                .setPixelFormat(PixelFormat.RGBA).setPixelType(PixelType.FLOAT).build();
            framebuffer.addColorAttachment(0, target.getMainTexture());
            framebuffer.drawBuffers(new int[]{0});
            require(framebuffer.isComplete(), "version check framebuffer incomplete");
            framebuffer.bind();
            GL11.glViewport(0, 0, 4, 4);
            GL11.glDisable(GL11.GL_ALPHA_TEST); GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glColorMask(true, true, true, true);
            GL11.glClearColor(0, 0, 0, 0); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GLSMPrograms.glUseProgram(program);
            // ProgramCreator bypasses ProgramBuilder's uniform manager. The
            // compatibility transform multiplies gl_Color by this uniform.
            int colorModulator = GLSMPrograms.glGetUniformLocation(program, "iris_ColorModulator");
            require(colorModulator >= 0, "compatibility color modulator uniform missing");
            GLSMPrograms.glUniform4f(colorModulator, 1, 1, 1, 1);
            int alpha = GLSMPrograms.glGetUniformLocation(program, "iris_currentAlphaFunc");
            if (alpha >= 0) GLSMPrograms.glUniform1i(alpha, 7);
            BufferBuilder buffer = new BufferBuilder(256);
            buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            for (double[] p : new double[][]{{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) {
                buffer.pos(p[0], p[1], 0).color(128, 64, 32, 255).endVertex();
            }
            buffer.finishDrawing();
            new WorldVertexBufferUploader().draw(buffer);
            framebuffer.readBuffer(0);
            FloatBuffer pixels = BufferUtils.createFloatBuffer(4);
            GLSMFramebuffer.glReadPixels(2, 2, 1, 1, GL11.GL_RGBA, GL11.GL_FLOAT, pixels);
            float[] expected = {64f / 255f, 64f / 255f, 64f / 255f, 1f};
            for (int i = 0; i < 4; i++) {
                float actual = pixels.get(i);
                require(Math.abs(actual - expected[i]) < 0.003f, "compatibility output channel " + i + ": " + actual);
            }
        } finally {
            if (program != 0) GLSMPrograms.glDeleteProgram(program);
            if (vertex != null) vertex.destroy();
            if (fragment != null) fragment.destroy();
            framebuffer.destroy();
            if (target != null) target.destroy();
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GLSMAttribStack.glPopClientAttrib(); GLSMAttribStack.glPopAttrib();
            GLSMPrograms.glUseProgram(previousProgram);
        }
    }

    private ShaderVersionChecks() {}
}
