package iriscr.checks;

import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import com.gtnewhorizons.angelica.glsm.GLSMAttribStack;
import net.coderbot.iris.gbuffer_overrides.state.StateTracker;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.coderbot.iris.pipeline.ShadowRenderer;
import com.gtnewhorizons.angelica.compat.mojang.Camera;
import net.minecraft.util.math.AxisAlignedBB;
import net.coderbot.iris.shadows.ShadowRenderTargets;
import org.jetbrains.annotations.Nullable;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/** One-shot, opt-in readback of the actual shadow pass and its enclosing GL state. */
public final class ShadowPassChecks {
    public record Result(int resolution, int writtenDepthPixels, long depthHash, long terrainDepthHash, Set<Integer> materialIds,
                         float[] modelView, float[] projection, String frustumClass, boolean nearBoxVisible,
                         boolean farBoxVisible, List<String> restorationFailures) {}

    private record State(int readFramebuffer, int drawFramebuffer, int readBuffer, int program, int[] viewport,
                         boolean texture0, boolean texture1, boolean trackedTexture0, boolean trackedTexture1, int textureBinding0, int attribDepth) {
        static State capture() {
            IntBuffer viewport = BufferUtils.createIntBuffer(4);
            GLSMQueries.glGetInteger(GL11.GL_VIEWPORT, viewport);
            return new State(GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING),
                GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), GLSMQueries.glGetInteger(GL11.GL_READ_BUFFER),
                GLSMQueries.glGetInteger(GL20.GL_CURRENT_PROGRAM),
                new int[] {viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3)},
                GLSMTextures.getTextures().getTextureUnitStates(0).isEnabled(),
                GLSMTextures.getTextures().getTextureUnitStates(1).isEnabled(),
                StateTracker.INSTANCE.albedoSampler, StateTracker.INSTANCE.lightmapSampler, GLSMTextures.getBoundTextureForServerState(0), GLSMAttribStack.getAttribDepth());
        }
    }

    private static boolean armed;
    private static boolean decodeMaterialIds;
    @Nullable private static State before;
    @Nullable private static Result result;

    public static void arm() {
        arm(true);
    }

    /** Real packs supply arbitrary shadow colors; only the IR6 fixture encodes material IDs there. */
    public static void arm(boolean decodeFixtureMaterialIds) {
        result = null;
        before = null;
        decodeMaterialIds = decodeFixtureMaterialIds;
        armed = true;
    }

    @Nullable public static Result take() {
        Result taken = result;
        result = null;
        return taken;
    }

    public static void beforePass() {
        if (armed) before = State.capture();
    }

    /** Called after all shadow draws, before mipmaps and while the shadow targets are active. */
    public static void sample() {
        if (!armed) return;
        ShadowRenderTargets targets = ShadowRenderer.CURRENT_TARGETS;
        if (!ShadowRenderer.ACTIVE || targets == null) throw new IllegalStateException("Shadow sample outside shadow pass");
        int resolution = targets.getResolution();
        int count = Math.multiplyExact(resolution, resolution);
        FloatBuffer depth = BufferUtils.createFloatBuffer(count);
        ByteBuffer colors = decodeMaterialIds ? BufferUtils.createByteBuffer(Math.multiplyExact(count, 4)) : null;
        int previousFramebuffer = GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousReadBuffer = GLSMQueries.glGetInteger(GL11.GL_READ_BUFFER);
        int sourceReadBuffer = 0;
        boolean sourceBound = false;
        try {
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, targets.getDepthSourceFb().getId());
            sourceBound = true;
            sourceReadBuffer = GLSMQueries.glGetInteger(GL11.GL_READ_BUFFER);
            GLSMFramebuffer.glReadPixels(0, 0, resolution, resolution, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, depth);
            if (colors != null) {
                GLSMFramebuffer.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
                GLSMFramebuffer.glReadPixels(0, 0, resolution, resolution, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, colors);
            }
        } finally {
            if (sourceBound) GLSMFramebuffer.glReadBuffer(sourceReadBuffer);
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousFramebuffer);
            GLSMFramebuffer.glReadBuffer(previousReadBuffer);
        }
        int written = 0;
        long hash = 0xcbf29ce484222325L;
        long terrainHash = 0xcbf29ce484222325L;
        Set<Integer> ids = new TreeSet<>();
        for (int i = 0; i < count; i++) {
            float value = depth.get(i);
            if (value < 1.0f) {
                written++;
                hash = (hash ^ i) * 0x100000001b3L;
                hash = (hash ^ Float.floatToIntBits(value)) * 0x100000001b3L;
                int encoded = colors == null ? 0 : (colors.get(i * 4) & 255) | ((colors.get(i * 4 + 1) & 255) << 8);
                if (encoded != 0) ids.add(encoded - 1);
                if (encoded - 1 == 100) {
                    terrainHash = (terrainHash ^ i) * 0x100000001b3L;
                    terrainHash = (terrainHash ^ Float.floatToIntBits(value)) * 0x100000001b3L;
                }
            }
        }
        final var origin = Camera.INSTANCE.getEntityPos();
        final boolean near = ShadowRenderer.FRUSTUM.isBoundingBoxInFrustum(new AxisAlignedBB(origin.x - 2, origin.y - 2, origin.z - 2,
            origin.x + 2, origin.y + 2, origin.z + 2));
        final boolean far = ShadowRenderer.FRUSTUM.isBoundingBoxInFrustum(new AxisAlignedBB(origin.x + 10000, origin.y, origin.z,
            origin.x + 10002, origin.y + 2, origin.z + 2));
        result = new Result(resolution, written, hash, terrainHash, Set.copyOf(ids), ShadowRenderer.MODELVIEW.get(new float[16]),
            ShadowRenderer.PROJECTION.get(new float[16]), ShadowRenderer.FRUSTUM.getClass().getName(), near, far, List.of());
    }

    /** Called after the enclosing pipeline has restored its phase and framebuffer. */
    public static void afterPass() {
        if (!armed) return;
        armed = false;
        if (result == null || before == null) return;
        State after = State.capture();
        LogManager.getLogger("iriscr-checks").info(
            "IR6 shadow state before/after: texture0={}/{}, texture1={}/{}, tracked0={}/{}, tracked1={}/{}, textureBinding0={}/{}, attribDepth={}/{}",
            before.texture0, after.texture0, before.texture1, after.texture1, before.trackedTexture0, after.trackedTexture0,
            before.trackedTexture1, after.trackedTexture1, before.textureBinding0, after.textureBinding0, before.attribDepth, after.attribDepth);
        List<String> failures = new ArrayList<>();
        if (before.readFramebuffer != after.readFramebuffer) failures.add("read framebuffer: " + before.readFramebuffer + " -> " + after.readFramebuffer);
        if (before.drawFramebuffer != after.drawFramebuffer) failures.add("draw framebuffer: " + before.drawFramebuffer + " -> " + after.drawFramebuffer);
        if (before.readBuffer != after.readBuffer) failures.add("read buffer: " + before.readBuffer + " -> " + after.readBuffer);
        if (before.program != after.program) failures.add("program: " + before.program + " -> " + after.program);
        if (!Arrays.equals(before.viewport, after.viewport)) failures.add("viewport: " + Arrays.toString(before.viewport) + " -> " + Arrays.toString(after.viewport));
        if (before.texture0 != after.texture0 || before.texture1 != after.texture1) failures.add("texture enables 0/1: " + before.texture0 + "/" + before.texture1 + " -> " + after.texture0 + "/" + after.texture1);
        if (before.trackedTexture0 != after.trackedTexture0 || before.trackedTexture1 != after.trackedTexture1) failures.add("tracked texture inputs 0/1: " + before.trackedTexture0 + "/" + before.trackedTexture1 + " -> " + after.trackedTexture0 + "/" + after.trackedTexture1);
        if (before.textureBinding0 != after.textureBinding0) failures.add("texture binding 0: " + before.textureBinding0 + " -> " + after.textureBinding0);
        if (before.attribDepth != after.attribDepth) failures.add("attribute stack depth: " + before.attribDepth + " -> " + after.attribDepth);
        if (ShadowRenderer.ACTIVE || ShadowRenderer.CURRENT_TARGETS != null) failures.add("shadow pass still active");
        result = new Result(result.resolution, result.writtenDepthPixels, result.depthHash, result.terrainDepthHash, result.materialIds,
            result.modelView, result.projection, result.frustumClass, result.nearBoxVisible, result.farBoxVisible, List.copyOf(failures));
        before = null;
    }

    private ShadowPassChecks() {}
}
