package net.coderbot.iris.samplers;

import static iriscr.checks.IrisGlChecks.require;

import com.google.common.collect.ImmutableSet;
import com.gtnewhorizons.angelica.glsm.GLSMAttribStack;
import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMPrograms;
import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import com.gtnewhorizons.angelica.glsm.RenderSystem;
import com.gtnewhorizons.angelica.glsm.shader.ShaderType;
import com.gtnewhorizons.angelica.glsm.texture.DepthBufferFormat;
import com.gtnewhorizons.angelica.glsm.texture.InternalTextureFormat;
import com.gtnewhorizons.angelica.glsm.texture.PixelFormat;
import com.gtnewhorizons.angelica.glsm.texture.PixelType;
import java.nio.FloatBuffer;
import net.coderbot.iris.gl.framebuffer.GlFramebuffer;
import net.coderbot.iris.gl.program.ProgramSamplers;
import net.coderbot.iris.gl.shader.GlShader;
import net.coderbot.iris.gl.shader.ProgramCreator;
import net.coderbot.iris.pipeline.ShadowRenderer;
import net.coderbot.iris.rendertarget.DepthTexture;
import net.coderbot.iris.rendertarget.RenderTarget;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

/** Native raw-depth and comparison reads through Iris's linked-type sampler wiring. */
public final class ShadowSamplerGlChecks {
    private static final String VERTEX = """
        #version 330 core
        layout(location = 0) in vec4 position;
        void main() { gl_Position = position; }
        """;

    public static void run() {
        require(RenderSystem.getMaxGlslVersion() == 330 && RenderSystem.supportsSamplerObjects(),
            "shadow sampler check requires GL 3.3 sampler objects");
        int read = GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int draw = GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousProgram = GLSMPrograms.getActiveProgram();
        int activeTexture = GLSMTextures.getActiveTextureUnit();
        int[] previousSampler = {samplerBinding(0), samplerBinding(1)};
        int[] previousTexture = new int[2];
        for (int i = 0; i < 2; i++) {
            GLSMTextures.glActiveTexture(GL13.GL_TEXTURE0 + i);
            previousTexture[i] = GLSMQueries.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        }
        GLSMAttribStack.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GLSMAttribStack.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        DepthTexture depth = null;
        RenderTarget color = null;
        GlFramebuffer depthFramebuffer = null, outputFramebuffer = null;
        try {
            depth = new DepthTexture(4, 4, DepthBufferFormat.DEPTH);
            // Start from comparison-enabled texture state to verify that the
            // actual shadow setup resets it when sampler objects are available.
            RenderSystem.texParameteri(depth.getTextureId(), GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL30.GL_COMPARE_REF_TO_TEXTURE);
            ShadowRenderer.configureDepthCompareMode(depth.getTextureId(), true);
            color = RenderTarget.builder().setDimensions(4, 4).setInternalFormat(InternalTextureFormat.RGBA32F)
                .setPixelFormat(PixelFormat.RGBA).setPixelType(PixelType.FLOAT).build();
            depthFramebuffer = new GlFramebuffer();
            depthFramebuffer.addColorAttachment(0, color.getMainTexture());
            depthFramebuffer.addDepthAttachment(depth.getTextureId());
            depthFramebuffer.drawBuffers(new int[]{0});
            require(depthFramebuffer.isComplete(), "shadow depth framebuffer incomplete");
            depthFramebuffer.bind();
            GL11.glDepthMask(true);
            GL11.glClearDepth(0.25);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            outputFramebuffer = new GlFramebuffer();
            outputFramebuffer.addColorAttachment(0, color.getMainTexture());
            outputFramebuffer.drawBuffers(new int[]{0});
            require(outputFramebuffer.isComplete(), "shadow sampler output framebuffer incomplete");
            outputFramebuffer.bind();
            GL11.glViewport(0, 0, 4, 4);
            GL11.glDisable(GL11.GL_DEPTH_TEST); GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_CULL_FACE); GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glColorMask(true, true, true, true);
            // Both alias orders exercise raw+comparison on the very same depth texture,
            // including when the legacy global directive asks for hardware filtering.
            check(depth, outputFramebuffer, "shadowtex0", "shadow");
            check(depth, outputFramebuffer, "shadow", "shadowtex0");
        } finally {
            if (depthFramebuffer != null) depthFramebuffer.destroy();
            if (outputFramebuffer != null) outputFramebuffer.destroy();
            if (color != null) color.destroy();
            if (depth != null) depth.destroy();
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GLSMAttribStack.glPopClientAttrib(); GLSMAttribStack.glPopAttrib();
            GLSMPrograms.glUseProgram(previousProgram);
            for (int i = 0; i < 2; i++) {
                RenderSystem.bindSamplerToUnit(i, previousSampler[i]);
                GLSMTextures.glActiveTexture(GL13.GL_TEXTURE0 + i);
                GLSMTextures.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture[i]);
            }
            GLSMTextures.glActiveTexture(GL13.GL_TEXTURE0 + activeTexture);
        }
    }

    private static void check(DepthTexture depth, GlFramebuffer output, String raw, String compare) {
        String fragmentSource = "#version 330 core\nuniform sampler2D " + raw + ";\nuniform sampler2DShadow " + compare + ";\n"
            + "out vec4 color;\nvoid main() { color = vec4(texture(" + raw + ", vec2(0.5)).r, "
            + "texture(" + compare + ", vec3(0.5, 0.5, 0.1)), texture(" + compare + ", vec3(0.5, 0.5, 0.9)), 1.0); }\n";
        GlShader vertex = null, fragment = null;
        ProgramSamplers samplers = null;
        int program = 0;
        try {
            vertex = new GlShader(ShaderType.VERTEX, "ir7-shadow-sampler.vsh", VERTEX);
            fragment = new GlShader(ShaderType.FRAGMENT, "ir7-shadow-sampler.fsh", fragmentSource);
            program = ProgramCreator.create("ir7-shadow-sampler", vertex, fragment);
            ProgramSamplers.Builder builder = ProgramSamplers.builder(program, ImmutableSet.of());
            require(Boolean.FALSE.equals(builder.isShadowSampler(raw)), "raw linked sampler type");
            require(Boolean.TRUE.equals(builder.isShadowSampler(compare)), "shadow linked sampler type");
            require(IrisSamplers.addShadowDepthSamplers(builder, depth::getTextureId, true, false, "shadowtex0", "shadow"),
                "shadow sampler aliases not bound");
            samplers = builder.build();
            GLSMPrograms.glUseProgram(program);
            samplers.update();
            int rawSampler = samplerBinding(0);
            int compareSampler = samplerBinding(1);
            require(rawSampler == 0, "raw depth must use texture's no-comparison state");
            require(compareSampler != 0, "shadow comparison sampler not bound");
            GLSMTextures.glActiveTexture(GL13.GL_TEXTURE0);
            require(GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE) == GL11.GL_NONE,
                "raw depth texture has comparison enabled");
            GL11.glClearColor(0, 0, 0, 0); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            BufferBuilder buffer = new BufferBuilder(256);
            buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
            for (double[] p : new double[][]{{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) buffer.pos(p[0], p[1], 0).endVertex();
            buffer.finishDrawing();
            new WorldVertexBufferUploader().draw(buffer);
            output.readBuffer(0);
            FloatBuffer pixel = BufferUtils.createFloatBuffer(4);
            GLSMFramebuffer.glReadPixels(2, 2, 1, 1, GL11.GL_RGBA, GL11.GL_FLOAT, pixel);
            float[] expected = {0.25f, 1f, 0f, 1f};
            for (int i = 0; i < 4; i++) {
                require(Math.abs(pixel.get(i) - expected[i]) < 0.003f,
                    "depth/compare result " + raw + "/" + compare + " channel " + i + ": " + pixel.get(i));
            }
        } finally {
            if (samplers != null) samplers.removeListeners();
            if (program != 0) GLSMPrograms.glDeleteProgram(program);
            if (vertex != null) vertex.destroy();
            if (fragment != null) fragment.destroy();
        }
    }

    private static int samplerBinding(int unit) {
        GLSMTextures.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        return GLSMQueries.glGetInteger(GL33.GL_SAMPLER_BINDING);
    }

    private ShadowSamplerGlChecks() {}
}
