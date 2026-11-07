package net.coderbot.iris.rendertarget;

import static iriscr.checks.IrisGlChecks.noError;
import static iriscr.checks.IrisGlChecks.require;

import com.google.common.collect.ImmutableSet;
import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import com.gtnewhorizons.angelica.glsm.texture.DepthBufferFormat;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import net.coderbot.iris.gl.framebuffer.GlFramebuffer;
import net.coderbot.iris.shaderpack.PackDirectives;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** Pixel/readback checks of the real Iris target owner, including its package-private resize path. */
public final class RenderTargetGlChecks {
    public static void run(PackDirectives directives) {
        DepthTexture depth = new DepthTexture(32, 24, DepthBufferFormat.DEPTH24);
        RenderTargets targets = null;
        GlFramebuffer copy = new GlFramebuffer();
        List<Integer> textures = new ArrayList<>();
        List<Integer> framebuffers = new ArrayList<>();
        try {
            targets = new RenderTargets(32, 24, depth.getTextureId(), 0, DepthBufferFormat.DEPTH24,
                directives.getRenderTargetDirectives().getRenderTargetSettings(), directives);
            for (int i = 0; i < targets.getRenderTargetCount(); i++) {
                textures.add(targets.get(i).getMainTexture()); textures.add(targets.get(i).getAltTexture());
            }
            textures.add(targets.getDepthTextureNoTranslucents().getTextureId());
            textures.add(targets.getDepthTextureNoHand().getTextureId());
            ParityFlipState parity = new ParityFlipState(true);
            targets.setParityState(parity);
            GlFramebuffer fb = targets.createColorFramebufferWithDepth(ImmutableSet.of(0, 1), new int[]{0, 1});
            parity.finalizeParitySet(ImmutableSet.of(0, 1), IntArrayList.of(1));
            targets.finalizeParity();
            framebuffers.add(fb.getId());
            require(fb.isComplete(), "even framebuffer incomplete");
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glColorMask(true, true, true, true);
            GL11.glDepthMask(true);
            GL11.glClearColor(1, 0, 0, 1);
            GL11.glClearDepth(0.375);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            color(fb, 0, 1, 0, 0); color(fb, 1, 1, 0, 0);

            fb.drawBuffers(new int[]{1});
            GL11.glClearColor(0, 0, 1, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            color(fb, 0, 1, 0, 0); color(fb, 1, 0, 0, 1);
            fb.drawBuffers(new int[]{0, 1});
            parity.onFrameStart(); fb.bind();
            framebuffers.add(fb.getId());
            require(fb.getColorAttachment(0) == targets.get(0).getAltTexture(), "odd target does not flip");
            require(fb.getColorAttachment(1) == targets.get(1).getMainTexture(), "cleared target unexpectedly flips");
            GL11.glClearColor(0, 1, 0, 1); GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            color(fb, 0, 0, 1, 0);
            parity.onFrameStart(); fb.bind();
            color(fb, 0, 1, 0, 0); color(fb, 1, 0, 1, 0);

            targets.copyPreTranslucentDepth();
            targets.copyPreHandDepth();
            for (DepthTexture copied : new DepthTexture[]{targets.getDepthTextureNoTranslucents(), targets.getDepthTextureNoHand()}) {
                copy.addColorAttachment(0, targets.get(0).getMainTexture());
                copy.addDepthAttachment(copied.getTextureId()); copy.drawBuffers(new int[]{0}); copy.readBuffer(0);
                require(copy.isComplete(), "copied depth framebuffer incomplete");
                FloatBuffer pixel = BufferUtils.createFloatBuffer(1);
                GLSMFramebuffer.glReadPixels(0, 0, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, pixel);
                require(Math.abs(pixel.get(0) - 0.375f) < 0.0001f, "depth copy value " + pixel.get(0));
            }
            depth.resize(13, 9, DepthBufferFormat.DEPTH24);
            require(targets.resizeIfNeeded(1, depth.getTextureId(), 13, 9, DepthBufferFormat.DEPTH24, directives), "resize not detected");
            require(targets.isFullClearRequired(), "resize did not request full clear");
            for (int texture : textures) {
                GLSMTextures.glBindTexture(GL11.GL_TEXTURE_2D, texture);
                require(GLSMTextures.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) == 13, "texture resize width");
                require(GLSMTextures.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) == 9, "texture resize height");
            }
            require(fb.isComplete(), "resized framebuffer incomplete");
            noError();
        } finally {
            copy.destroy();
            if (targets != null) targets.destroy();
            depth.destroy();
        }
        for (int texture : textures) require(!GLSMTextures.glIsTexture(texture), "texture leaked " + texture);
        for (int framebuffer : framebuffers) require(!GLSMFramebuffer.glIsFramebuffer(framebuffer), "framebuffer leaked " + framebuffer);
    }

    public static void colorTexture() {
        GlFramebuffer fb = new GlFramebuffer();
        ColorTexture color = null;
        int texture = 0;
        try {
            fb.bind(); color = new ColorTexture(8, 8); texture = color.getTextureId();
            fb.drawBuffers(new int[]{0}); fb.readBuffer(0);
            require(fb.isComplete(), "ColorTexture framebuffer incomplete");
            noError();
        } finally {
            if (color != null) color.destroy();
            fb.destroy();
        }
        require(!GLSMTextures.glIsTexture(texture), "ColorTexture leaked");
    }

    private static void color(GlFramebuffer fb, int attachment, float r, float g, float b) {
        fb.bind(); fb.readBuffer(attachment);
        FloatBuffer rgba = BufferUtils.createFloatBuffer(4);
        GLSMFramebuffer.glReadPixels(0, 0, 1, 1, GL11.GL_RGBA, GL11.GL_FLOAT, rgba);
        require(Math.abs(rgba.get(0) - r) < 0.005f && Math.abs(rgba.get(1) - g) < 0.005f
            && Math.abs(rgba.get(2) - b) < 0.005f && Math.abs(rgba.get(3) - 1f) < 0.005f,
            "color attachment " + attachment + " got " + rgba.get(0) + "," + rgba.get(1) + "," + rgba.get(2));
    }
    private RenderTargetGlChecks() {}
}
