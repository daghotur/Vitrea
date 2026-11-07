package iriscr.checks;

import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import iriscr.terrain.TerrainMeshContext;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.coderbot.iris.Iris;
import net.coderbot.iris.celeritas.CeleritasTerrainPipeline;
import net.coderbot.iris.celeritas.IrisTerrainPass;
import net.coderbot.iris.gl.framebuffer.GlFramebuffer;
import net.coderbot.iris.rendertarget.IRenderTargetExt;
import net.coderbot.iris.uniforms.CapturedRenderingState;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Opt-in IR5 probe of one world frame: the order of Iris frame boundaries with the bound framebuffer, the material ID
 * the terrain program wrote to colortex1 at the screen centre, and main-framebuffer pixels after the final pass.
 */
public final class FrameChecks {
    private static boolean armed;
    private static final List<String> events = new ArrayList<>();
    private static int gbufferId = Integer.MIN_VALUE;
    private static int[] gbufferNormal;
    private static final Set<Integer> materials = new TreeSet<>();
    private static int normalDirections;
    @Nullable private static Result result;

    /** @param centre main framebuffer RGBA at the screen centre, finalMarker at (2, h/2), compositeMarker at (w/2, 2) */
    public record Result(List<String> events, int gbufferId, Set<Integer> materials, int[] gbufferNormal, int normalDirections,
                         int mainFramebuffer, int width, int height, int depthWidth, int depthHeight, int depthVersion, int generation,
                         int[] centre, int[] finalMarker, int[] compositeMarker) {}

    public static void arm() {
        events.clear();
        gbufferId = Integer.MIN_VALUE;
        gbufferNormal = null;
        materials.clear();
        normalDirections = 0;
        result = null;
        armed = true;
    }

    @Nullable
    public static Result take() {
        final Result taken = result;
        result = null;
        return taken;
    }

    public static void event(String name) {
        if (armed) events.add(name + "@" + GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING));
    }

    /** Reads colortex1 of the solid terrain framebuffer, which the check pack's terrain program fills with block ID + 1. */
    public static void opaqueTerrainDone() {
        if (!armed || events.isEmpty()) return;
        final CeleritasTerrainPipeline terrain = Iris.getPipelineManager().getPipelineNullable().getCeleritasTerrainPipeline();
        if (terrain == null) return;
        final GlFramebuffer framebuffer = terrain.getPassInfo(IrisTerrainPass.GBUFFER_SOLID).framebuffer();
        final Framebuffer main = Minecraft.getMinecraft().getFramebuffer();
        final int previous = GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        framebuffer.bindAsReadBuffer();
        framebuffer.readBuffer(1);
        final int w = main.framebufferWidth, h = main.framebufferHeight;
        final ByteBuffer ids = BufferUtils.createByteBuffer(w * h * 4);
        GLSMFramebuffer.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, ids);
        final int centre = (h / 2 * w + w / 2) * 4;
        gbufferId = material(ids, centre);
        framebuffer.readBuffer(2);
        final ByteBuffer normals = BufferUtils.createByteBuffer(w * h * 4);
        GLSMFramebuffer.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, normals);
        gbufferNormal = rgba(normals, centre);
        final Set<Integer> directions = new TreeSet<>();
        for (int y = 0; y < h; y += 8) {
            for (int x = 0; x < w; x += 8) {
                final int at = (y * w + x) * 4;
                final int id = material(ids, at);
                if (id < 0) continue;
                materials.add(id);
                directions.add((normals.get(at) & 255) << 16 | (normals.get(at + 1) & 255) << 8 | (normals.get(at + 2) & 255));
            }
        }
        normalDirections = directions.size();
        framebuffer.readBuffer(0);
        GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
    }

    public static void finalDone() {
        if (!armed || events.isEmpty()) return;
        event("final");
        final Framebuffer main = Minecraft.getMinecraft().getFramebuffer();
        final int previous = GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.framebufferObject);
        GLSMFramebuffer.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
        final int w = main.framebufferWidth, h = main.framebufferHeight;
        final IRenderTargetExt target = (IRenderTargetExt) main;
        final int previousTexture = GLSMQueries.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GLSMTextures.glBindTexture(GL11.GL_TEXTURE_2D, target.iris$getDepthTextureId());
        final int dw = GLSMTextures.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        final int dh = GLSMTextures.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        GLSMTextures.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        result = new Result(new ArrayList<>(events), gbufferId, new TreeSet<>(materials), gbufferNormal, normalDirections,
            main.framebufferObject, w, h, dw, dh, target.iris$getDepthBufferVersion(),
            Iris.getPipelineManager().getVersionCounterForSodiumShaderReload(), pixel(w / 2, h / 2), pixel(2, h / 2), pixel(w / 2, 2));
        GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
        armed = false;
    }

    private static int[] pixel(int x, int y) {
        final ByteBuffer rgba = BufferUtils.createByteBuffer(4);
        GLSMFramebuffer.glReadPixels(x, y, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
        return rgba(rgba, 0);
    }

    private static int[] rgba(ByteBuffer data, int at) {
        return new int[]{data.get(at) & 255, data.get(at + 1) & 255, data.get(at + 2) & 255, data.get(at + 3) & 255};
    }

    private static int material(ByteBuffer data, int at) {
        return (data.get(at) & 255) + 256 * (data.get(at + 1) & 255) - 1;
    }

    /**
     * Material IDs of the blocks the view ray passes through before the first opaque cube; the centre pixel shows
     * geometry of one of them.
     */
    public static Set<Integer> idsAlongView() {
        final Minecraft mc = Minecraft.getMinecraft();
        final World world = mc.world;
        final Entity view = mc.getRenderViewEntity();
        final float partialTicks = CapturedRenderingState.INSTANCE.getTickDelta();
        final Vec3d eye = view.getPositionEyes(partialTicks);
        final Vec3d look = view.getLook(partialTicks);
        final Set<Integer> ids = new LinkedHashSet<>();
        BlockPos last = null;
        for (double t = 0; t < 192; t += 0.05) {
            final BlockPos pos = new BlockPos(eye.x + look.x * t, eye.y + look.y * t, eye.z + look.z * t);
            if (pos.equals(last)) continue;
            last = pos;
            IBlockState state = world.getBlockState(pos);
            if (state.getMaterial() == Material.AIR) continue;
            try {
                state = state.getActualState(world, pos);
            } catch (Exception ignored) {
                // as BlockRendererDispatcher does
            }
            ids.add(TerrainMeshContext.materialId(state, world, pos, world.getTotalWorldTime()));
            if (state.isOpaqueCube()) break;
        }
        return ids;
    }

    private FrameChecks() {}
}
