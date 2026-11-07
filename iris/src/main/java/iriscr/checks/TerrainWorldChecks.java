package iriscr.checks;

import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import com.gtnewhorizons.angelica.mixins.interfaces.EntityRendererAccessor;
import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProviderHolder;
import com.gtnewhorizons.angelica.rendering.celeritas.iris.IrisExtendedChunkVertexType;
import iriscr.terrain.TerrainMeshContext;
import iriscr.terrain.TerrainMeshHolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.function.IntSupplier;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.LongAdder;
import net.coderbot.iris.Iris;
import net.coderbot.iris.block_rendering.BlockRenderingSettings;
import net.coderbot.iris.celeritas.CeleritasTerrainPipeline;
import net.coderbot.iris.celeritas.IrisTerrainPass;
import net.coderbot.iris.pipeline.DeferredWorldRenderingPipeline;
import net.coderbot.iris.pipeline.FixedFunctionWorldRenderingPipeline;
import net.coderbot.iris.pipeline.WorldRenderingPipeline;
import net.coderbot.iris.samplers.IrisSamplers;
import net.coderbot.iris.gl.uniform.UniformHolder;
import net.coderbot.iris.shadows.ShadowRenderingState;
import net.coderbot.iris.uniforms.FrameUpdateNotifier;
import net.coderbot.iris.uniforms.IdMapUniforms;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.chunk.RenderSectionManager;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildBuffers;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderInterface;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.vertex.builder.ChunkMeshBufferBuilder;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;
import org.taumc.celeritas.impl.render.terrain.compile.VintageChunkBuildContext;
import org.taumc.celeritas.impl.render.terrain.compile.task.ChunkBuilderMeshingTask;

/**
 * Opt-in IR4/IR5 world checks: which program draws each Celeritas terrain pass, section layouts across toggles, the
 * per-quad block data of real meshes from both meshing paths compared with the build's own world snapshot, and probed
 * frames through the check pack's composite and final passes.
 */
public final class TerrainWorldChecks {
    public static final boolean ENABLED = Boolean.getBoolean("iriscr.checkWorld");
    public static final boolean OBSERVE_PASSES = ENABLED || Boolean.getBoolean("iriscr.checkIr7");
    private static final Logger LOG = LogManager.getLogger("iriscr-checks");
    private static final String PACK = "iris-cr-check";
    private static final String INVALID_PACK = "iris-cr-check-invalid";
    private static final int STRIDE = IrisExtendedChunkVertexType.STRIDE;
    private static final float CELL_SLACK = 0.5f + 1 / 32f;

    // Fed by the terrain pass hook on the render thread
    private static final LongAdder irisPasses = new LongAdder();
    private static final LongAdder defaultPasses = new LongAdder();
    private static final LongAdder fallbackWhileActive = new LongAdder();
    private static final Map<IrisTerrainPass, String> programChecks = new ConcurrentHashMap<>();
    // Fed by chunk workers
    private static final LongAdder sections = new LongAdder();
    private static final LongAdder quads = new LongAdder();
    private static final LongAdder converted = new LongAdder();
    private static final LongAdder forcedLayerQuads = new LongAdder();
    private static final LongAdder extendedGeometry = new LongAdder();
    private static final LongAdder mismatches = new LongAdder();
    private static final ConcurrentLinkedQueue<String> samples = new ConcurrentLinkedQueue<>();
    private static final Map<Integer, LongAdder> ids = new ConcurrentHashMap<>();

    private static final List<String> failed = Collections.synchronizedList(new ArrayList<>());
    private static final List<String> frameFailed = new ArrayList<>();

    public static void start() {
        if (ENABLED) MinecraftForge.EVENT_BUS.register(new Driver());
    }

    public static void terrainPass(TerrainRenderPass pass, boolean active, GlProgram<ChunkShaderInterface> override) {
        if (override != null) {
            irisPasses.increment();
        } else {
            defaultPasses.increment();
            if (active) fallbackWhileActive.increment();
        }
    }

    public record PassSnapshot(long irisPasses, long defaultPasses, long fallbackWhileActive,
                               Map<IrisTerrainPass, String> programs, List<String> failures) {}

    public static PassSnapshot passSnapshot() {
        return new PassSnapshot(irisPasses.sum(), defaultPasses.sum(), fallbackWhileActive.sum(),
            Map.copyOf(programChecks), List.copyOf(failed));
    }

    public static void resetPassObservations() {
        irisPasses.reset(); defaultPasses.reset(); fallbackWhileActive.reset(); programChecks.clear(); failed.clear();
    }

    /** First bind of each Iris pass after a reset: program, sampler units and gbuffer framebuffer. */
    public static void irisProgramBound(TerrainRenderPass pass, GlProgram<ChunkShaderInterface> program) {
        final boolean shadow = ShadowRenderingState.areShadowsCurrentlyBeingRendered();
        final IrisTerrainPass irisPass = IrisTerrainPass.fromTerrainPass(pass, shadow);
        if (programChecks.containsKey(irisPass)) return;
        final Minecraft mc = Minecraft.getMinecraft();
        final int current = GLSMQueries.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        final int albedo = boundTexture(IrisSamplers.ALBEDO_TEXTURE_UNIT);
        final int lightmap = boundTexture(IrisSamplers.LIGHTMAP_TEXTURE_UNIT);
        final int atlas = mc.getTextureMapBlocks().getGlTextureId();
        final int lightmapTexture = ((EntityRendererAccessor) mc.entityRenderer).getLightmapTexture().getGlTextureId();
        final int framebuffer = GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        final CeleritasTerrainPipeline terrain = Iris.getPipelineManager().getPipelineNullable().getCeleritasTerrainPipeline();
        final int expectedFramebuffer = terrain.getPassInfo(irisPass).framebuffer().getId();
        final String state = "pass=" + pass.name() + " program=" + current + "/" + program.handle() + " albedo=" + albedo + "/" + atlas
            + " lightmap=" + lightmap + "/" + lightmapTexture + " framebuffer=" + framebuffer + "/" + expectedFramebuffer;
        programChecks.put(irisPass, state);
        if (current != program.handle() || albedo != atlas || lightmap != lightmapTexture || framebuffer != expectedFramebuffer) {
            failed.add("terrain state " + irisPass + ": " + state);
        }
        LOG.info("IR4 WORLD program {}: {}", irisPass, state);
    }

    private static int boundTexture(int unit) {
        final int previous = GLSMQueries.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GLSMTextures.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        final int texture = GLSMQueries.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GLSMTextures.glActiveTexture(previous);
        return texture;
    }

    /** Decodes every quad a build produced and compares it with the block at its encoded position in the build's snapshot. */
    public static void verifySection(VintageChunkBuildContext context, ChunkBuildBuffers buffers) {
        final TerrainMeshContext mesh = ((TerrainMeshHolder) context).iriscr$mesh();
        if (!mesh.isActive()) return;
        sections.increment();
        converted.add(mesh.convertedQuads());
        final IBlockAccess slice = mesh.sectionAccess();
        if (slice == null) return;
        final int ox = context.getOffX(), oy = context.getOffY(), oz = context.getOffZ();
        for (TerrainRenderPass pass : buffers.getBuilderPasses()) {
            final List<ChunkMeshBufferBuilder> seen = new ArrayList<>();
            for (ModelQuadFacing facing : ModelQuadFacing.VALUES) {
                final ChunkMeshBufferBuilder vertices = buffers.get(pass).getVertexBuffer(facing);
                // sorted passes keep one buffer for every facing
                if (vertices.isEmpty() || seen.stream().anyMatch(b -> b == vertices)) continue;
                seen.add(vertices);
                final ByteBuffer data = vertices.slice().order(ByteOrder.nativeOrder());
                for (int q = 0; q < vertices.count() / 4; q++) verifyQuad(data, q * STRIDE * 4, pass, buffers, slice, ox, oy, oz);
            }
        }
    }

    private static void verifyQuad(ByteBuffer data, int at, TerrainRenderPass pass, ChunkBuildBuffers buffers, IBlockAccess slice, int ox, int oy, int oz) {
        quads.increment();
        final float[] centre = new float[3];
        int cx = 0, cy = 0, cz = 0;
        for (int v = 0; v < 4; v++) {
            final int base = at + v * STRIDE;
            final int x = (int) Math.floor(data.getFloat(base) + data.get(base + 44) / 64f);
            final int y = (int) Math.floor(data.getFloat(base + 4) + data.get(base + 45) / 64f);
            final int z = (int) Math.floor(data.getFloat(base + 8) + data.get(base + 46) / 64f);
            if (v == 0) {
                cx = x; cy = y; cz = z;
            } else if (x != cx || y != cy || z != cz) {
                mismatch("vertices of one quad name cells " + cx + "," + cy + "," + cz + " and " + x + "," + y + "," + z);
                return;
            }
            for (int c = 0; c < 3; c++) centre[c] += data.getFloat(base + c * 4) / 4;
        }
        if ((cx | cy | cz) < 0 || cx > 15 || cy > 15 || cz > 15) {
            mismatch("quad cell " + cx + "," + cy + "," + cz + " outside the section");
            return;
        }
        final BlockPos pos = new BlockPos(ox + cx, oy + cy, oz + cz);
        IBlockState state = slice.getBlockState(pos);
        try {
            state = state.getActualState(slice, pos);
        } catch (Exception ignored) {
            // BlockRendererDispatcher keeps the stored state in this case as well
        }
        final int entity = data.getInt(at + 40);
        final int id = (entity >>> 1) - 1;
        final int expectedId = TerrainMeshContext.materialId(state, slice, pos, Minecraft.getMinecraft().world.getTotalWorldTime());
        final int renderType = entity & 1;
        final int expectedType = state.getMaterial().isLiquid() ? 1 : 0;
        final int light = data.get(at + 47);
        final int expectedLight = state.getLightValue(slice, pos);
        if (id != expectedId || renderType != expectedType || light != expectedLight) {
            mismatch(state + " at " + pos + ": id " + id + "/" + expectedId + " type " + renderType + "/" + expectedType + " light " + light + "/" + expectedLight);
            return;
        }
        ids.computeIfAbsent(id, k -> new LongAdder()).increment();

        float distance = 0;
        for (int c = 0; c < 3; c++) distance = Math.max(distance, Math.abs(centre[c] - ((c == 0 ? cx : c == 1 ? cy : cz) + 0.5f)));
        if (distance > CELL_SLACK) {
            // a full cube's faces lie on its cell; only other models may reach into neighbours
            if (state.isFullCube()) {
                mismatch(state + " at " + pos + ": full-cube quad centre " + distance + " from its cell");
                return;
            }
            extendedGeometry.increment();
        }

        final float[] normal = faceNormal(data, at);
        final float dot = normal[0] * data.get(at + 36) / 127f + normal[1] * data.get(at + 37) / 127f + normal[2] * data.get(at + 38) / 127f;
        if (normal[3] > 1e-6f && Math.abs(dot - 1) > 0.05f) {
            mismatch(state + " at " + pos + ": stored normal differs from geometry, dot " + dot);
            return;
        }
        float u = 0, v = 0;
        for (int i = 0; i < 4; i++) { u += data.getFloat(at + i * STRIDE + 16) / 4; v += data.getFloat(at + i * STRIDE + 20) / 4; }
        final int midUv = data.getInt(at + 28);
        if (Math.abs((midUv & 0xFFFF) / 32768f - u) > 2 / 32768f || Math.abs((midUv >>> 16) / 32768f - v) > 2 / 32768f) {
            mismatch(state + " at " + pos + ": midTexCoord " + Integer.toHexString(midUv) + " for UV centre " + u + "," + v);
            return;
        }

        final BlockRenderLayer forced = TerrainMeshContext.packLayer(BlockRenderingSettings.INSTANCE.getBlockTypeIds(), state.getBlock());
        if (forced != null) {
            if (buffers.getRenderPassConfiguration().getMaterialForRenderType(forced).pass != pass) {
                mismatch(state + " at " + pos + ": pack layer " + forced + " drawn in " + pass.name());
                return;
            }
            forcedLayerQuads.increment();
        }
    }

    /** Unit normal of the quad's diagonals, as NormalHelper computes it; w = length before normalizing. */
    private static float[] faceNormal(ByteBuffer data, int at) {
        final float[] p = new float[12];
        for (int i = 0; i < 12; i++) p[i] = data.getFloat(at + (i / 3) * STRIDE + (i % 3) * 4);
        final float dx0 = p[6] - p[0], dy0 = p[7] - p[1], dz0 = p[8] - p[2];
        final float dx1 = p[9] - p[3], dy1 = p[10] - p[4], dz1 = p[11] - p[5];
        float nx = dy0 * dz1 - dz0 * dy1, ny = dz0 * dx1 - dx0 * dz1, nz = dx0 * dy1 - dy0 * dx1;
        final float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        return length > 0 ? new float[]{nx / length, ny / length, nz / length, length} : new float[]{0, 0, 0, 0};
    }

    private static void mismatch(String description) {
        mismatches.increment();
        if (samples.size() < 12) samples.add(description);
    }

    private static void resetCounters() {
        for (LongAdder counter : new LongAdder[]{irisPasses, defaultPasses, fallbackWhileActive, sections, quads, converted, forcedLayerQuads, extendedGeometry, mismatches}) {
            counter.reset();
        }
        programChecks.clear();
        samples.clear();
        ids.clear();
    }

    private static String counters() {
        final List<Integer> seenIds = new ArrayList<>(ids.keySet());
        Collections.sort(seenIds);
        final StringBuilder idText = new StringBuilder();
        for (int id : seenIds) idText.append(id).append('x').append(ids.get(id).sum()).append(' ');
        return "irisPasses=" + irisPasses.sum() + " defaultPasses=" + defaultPasses.sum() + " defaultWhileActive=" + fallbackWhileActive.sum()
            + " sections=" + sections.sum() + " quads=" + quads.sum() + " converted=" + converted.sum() + " forcedLayer=" + forcedLayerQuads.sum()
            + " extendedGeometry=" + extendedGeometry.sum() + " mismatches=" + mismatches.sum() + " ids=[" + idText.toString().trim() + "]";
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            failed.add(message);
            LOG.error("IR4 WORLD FAIL: {}", message);
        }
    }

    private static void requireFrame(boolean valid, String message) {
        if (!valid) {
            frameFailed.add(message);
            LOG.error("IR5 FRAME FAIL: {}", message);
        }
    }

    private enum Step { WAIT_WORLD, OFF, ENABLE, FAST, RELOAD, MATERIAL_VIEW, NORMAL_VIEW, RESIZE, RESIZE_BACK, REENTER_WAIT, REENTER, DISABLE, INVALID, RECOVER, RECOVER_OFF, DONE }

    /**
     * Off, both meshers, option/diagnostic reloads, resize, world re-entry, off again.
     * Each step waits for settled terrain, then probes one frame.
     */
    public static final class Driver {
        private static final Path OPTIONS = Iris.getShaderpacksDirectory().resolve(PACK + ".txt");
        private static final List<String> FRAME_ORDER = List.of("begin", "SOLID", "CUTOUT_MIPPED", "CUTOUT", "translucents", "TRANSLUCENT", "final");
        private Step step = Step.WAIT_WORLD;
        private int ticks, settled;
        private boolean probing;
        private FrameChecks.Result frame, offFrame, onFrame;
        private FrameChecks.Result beforeResize, resizedFrame;
        private RenderSectionManager previous;
        private WorldRenderingPipeline beforeReentry;
        private String originalPack;
        private boolean originalFast;
        private boolean ownsOptions;
        private int originalWidth, originalHeight;
        private String worldFolder, worldName;

        @SubscribeEvent
        public void onTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END || step == Step.DONE) return;
            final Minecraft mc = Minecraft.getMinecraft();
            if (step == Step.REENTER_WAIT) {
                if (++ticks == 1) {
                    requireFrame(mc.world == null && Iris.getPipelineManager().getPipelineNullable() == null,
                        "unload left a world pipeline alive");
                }
                if (ticks >= 20) {
                    next(Step.REENTER);
                    mc.launchIntegratedServer(worldFolder, worldName, null);
                }
                return;
            }
            final CeleritasWorldRenderer renderer = mc.world != null && mc.player != null ? CeleritasWorldRenderer.instanceNullable() : null;
            if (renderer == null || renderer.getRenderSectionManager() == null) {
                if (step == Step.WAIT_WORLD || step == Step.REENTER) {
                    if (++ticks < 2400) return;
                    requireFrame(false, step + ": world did not load in 2400 ticks");
                    finish();
                } else {
                    require(false, "world renderer gone during " + step);
                    finish();
                }
                return;
            }
            ticks++;
            settled = renderer.isTerrainRenderComplete() && renderer.getVisibleChunkCount() > 0 ? settled + 1 : 0;
            final boolean ready = settled >= 40;
            if (!ready && ticks < 2400) return;
            if (!ready) {
                require(false, step + ": terrain did not settle in 2400 ticks, " + counters());
                finish();
                return;
            }
            try {
                if (step == Step.WAIT_WORLD || probeFrame()) advance(mc, renderer);
            } catch (Exception | AssertionError e) {
                LOG.error("IR4 WORLD FAIL: " + step, e);
                failed.add(step + ": " + e);
                finish();
            }
        }

        /** Arms the frame probe on the first settled tick and reports when the next rendered frame has been read. */
        private boolean probeFrame() {
            if (!probing) {
                probing = true;
                FrameChecks.arm();
                return false;
            }
            frame = FrameChecks.take();
            return frame != null;
        }

        private void advance(Minecraft mc, CeleritasWorldRenderer renderer) throws IOException {
            final RenderSectionManager sections = renderer.getRenderSectionManager();
            final boolean extended = sections.getRenderPassConfiguration().defaultSolidMaterial().pass.vertexType() instanceof IrisExtendedChunkVertexType;
            LOG.info("IR4 WORLD {}: layout={} shadowLists={} active={} {}", step, extended ? "iris" : "default", sections.hasShadowPass(),
                IrisShaderProviderHolder.isActive(), counters());
            switch (step) {
                case WAIT_WORLD -> {
                    originalPack = Iris.getIrisConfig().getShaderPackName().orElse("");
                    originalFast = ChunkBuilderMeshingTask.USE_NEW_BLOCK_RENDERER;
                    originalWidth = mc.displayWidth;
                    originalHeight = mc.displayHeight;
                    if (mc.getIntegratedServer() == null) throw new IllegalStateException("checks require an integrated test world");
                    worldFolder = mc.getIntegratedServer().getFolderName();
                    worldName = mc.world.getWorldInfo().getWorldName();
                    require(!Iris.getIrisConfig().areShadersEnabled(), "shaders already enabled at world start");
                    if (Files.exists(OPTIONS)) throw new IOException("pack options file already present: " + OPTIONS);
                    ownsOptions = true;
                    next(Step.OFF);
                }
                case OFF -> {
                    require(!extended && !IrisShaderProviderHolder.isActive(), "off: Iris layout or terrain active");
                    require(irisPasses.sum() == 0 && defaultPasses.sum() > 0, "off: terrain passes " + counters());
                    offFrame = checkFrame("off", false);
                    shot(mc, "ir4-off");
                    previous = sections;
                    Iris.getIrisConfig().setShaderPackName(PACK);
                    Iris.toggleShaders(mc, true);
                    next(Step.ENABLE);
                }
                case ENABLE, FAST, RELOAD -> {
                    final WorldRenderingPipeline pipeline = Iris.getPipelineManager().getPipelineNullable();
                    require(pipeline instanceof DeferredWorldRenderingPipeline && pipeline.getCeleritasTerrainPipeline() != null,
                        step + ": pipeline " + (pipeline == null ? null : pipeline.getClass().getSimpleName()));
                    require(sections != previous && extended && IrisShaderProviderHolder.isActive(), step + ": sections not rebuilt in the Iris layout");
                    require(sections.hasShadowPass() == IrisShaderProviderHolder.wantsShadowRenderLists(), step + ": shadow lists " + sections.hasShadowPass());
                    require(irisPasses.sum() > 0 && fallbackWhileActive.sum() == 0, step + ": terrain programs " + counters());
                    require(programChecks.size() >= 2, step + ": Iris passes checked " + programChecks.keySet());
                    require(quads.sum() > 0 && mismatches.sum() == 0, step + ": meshes " + counters() + " " + samples);
                    require(ids.keySet().stream().filter(id -> id >= 0).count() >= 2, step + ": fewer than two material IDs " + ids.keySet());
                    final FrameChecks.Result shaded = checkFrame(step.name().toLowerCase(), true);
                    previous = sections;
                    if (step == Step.ENABLE) {
                        checkHeldItems(mc);
                        require(converted.sum() > 0, "fallback meshing produced no converted quads");
                        require(forcedLayerQuads.sum() > 0, "no quads of a block with a pack layer");
                        onFrame = shaded;
                        shot(mc, "ir5-frame");
                        ChunkBuilderMeshingTask.USE_NEW_BLOCK_RENDERER = true;
                        mc.renderGlobal.loadRenderers();
                        next(Step.FAST);
                    } else if (step == Step.FAST) {
                        require(quads.sum() > converted.sum(), "fast renderer wrote no quads: " + counters());
                        shot(mc, "ir4-on-fast");
                        // the option reload is compared with the fallback frame, so it meshes the same way
                        ChunkBuilderMeshingTask.USE_NEW_BLOCK_RENDERER = originalFast;
                        Files.write(OPTIONS, List.of("IR3_TINT=0.25"));
                        Iris.reload();
                        next(Step.RELOAD);
                    } else {
                        // the check pack multiplies terrain red by IR3_TINT: 0.75 before, 0.25 after the reload
                        final int[] before = onFrame.centre(), after = shaded.centre();
                        requireFrame(Math.abs(after[1] - before[1]) <= 3 && Math.abs(after[2] - before[2]) <= 3
                            && Math.abs(after[0] * 3 - before[0]) <= 9, "reload: centre " + Arrays.toString(before) + " -> " + Arrays.toString(after));
                        requireFrame(shaded.generation() > onFrame.generation(), "reload did not replace the pipeline generation");
                        shot(mc, "ir5-reload");
                        Files.write(OPTIONS, List.of("IR3_TINT=0.25", "IR5_VIEW=1"));
                        Iris.reload();
                        next(Step.MATERIAL_VIEW);
                    }
                }
                case MATERIAL_VIEW -> {
                    final FrameChecks.Result material = checkFrame("materials", true);
                    requireFrame(material.materials().stream().filter(ids::containsKey).count() >= 2,
                        "material view shows fewer than two mapped block IDs: " + material.materials());
                    final int encoded = material.gbufferId() + 1;
                    final int[] expected = {encoded % 16 * 17, encoded / 16 % 16 * 17, encoded / 256, 255};
                    requireFrame(Arrays.equals(material.centre(), expected), "material view: expected " + Arrays.toString(expected)
                        + ", got " + Arrays.toString(material.centre()));
                    shot(mc, "ir5-materials");
                    Files.write(OPTIONS, List.of("IR3_TINT=0.25", "IR5_VIEW=2"));
                    Iris.reload();
                    next(Step.NORMAL_VIEW);
                }
                case NORMAL_VIEW -> {
                    beforeResize = checkFrame("normals", true);
                    requireFrame(Arrays.equals(beforeResize.centre(), beforeResize.gbufferNormal()), "normal view differs from terrain's colortex2");
                    requireFrame(beforeResize.normalDirections() >= 2, "normal view has fewer than two surface directions");
                    double length = 0;
                    for (int c = 0; c < 3; c++) length += Math.pow(beforeResize.gbufferNormal()[c] / 255.0 * 2 - 1, 2);
                    requireFrame(Math.abs(length - 1) < 0.02, "normal at centre is not unit length: " + Arrays.toString(beforeResize.gbufferNormal()));
                    shot(mc, "ir5-normals");
                    mc.resize(originalWidth / 2, originalHeight / 2);
                    next(Step.RESIZE);
                }
                case RESIZE -> {
                    resizedFrame = checkFrame("resize", true);
                    requireFrame(resizedFrame.width() == originalWidth / 2 && resizedFrame.height() == originalHeight / 2, "resize did not change render size");
                    requireFrame(resizedFrame.depthVersion() > beforeResize.depthVersion(), "resize reused the depth buffer version");
                    requireFrame(resizedFrame.generation() == beforeResize.generation(), "resize unnecessarily recreated the pipeline");
                    shot(mc, "ir5-resize");
                    mc.resize(originalWidth, originalHeight);
                    next(Step.RESIZE_BACK);
                }
                case RESIZE_BACK -> {
                    final FrameChecks.Result restored = checkFrame("resize-back", true);
                    requireFrame(restored.width() == originalWidth && restored.height() == originalHeight, "render size did not return");
                    requireFrame(restored.depthVersion() > resizedFrame.depthVersion(), "restoring the size reused the depth buffer version");
                    requireFrame(Arrays.equals(restored.centre(), beforeResize.centre()), "resize changed the normal-view centre pixel");
                    previous = sections;
                    beforeReentry = Iris.getPipelineManager().getPipelineNullable();
                    next(Step.REENTER_WAIT);
                    mc.world.sendQuittingDisconnectingPacket();
                    mc.loadWorld(null);
                    mc.displayGuiScreen(new GuiMainMenu());
                }
                case REENTER -> {
                    final FrameChecks.Result entered = checkFrame("reenter", true);
                    requireFrame(sections != previous && extended && IrisShaderProviderHolder.isActive(), "re-entry did not build Iris sections");
                    requireFrame(Iris.getPipelineManager().getPipelineNullable() != beforeReentry, "re-entry reused the unloaded pipeline");
                    requireFrame(entered.generation() > beforeResize.generation(), "re-entry did not advance the pipeline generation");
                    requireFrame(Arrays.equals(entered.centre(), beforeResize.centre()), "re-entry changed the normal-view centre pixel");
                    shot(mc, "ir5-reenter");
                    previous = sections;
                    Iris.toggleShaders(mc, false);
                    next(Step.DISABLE);
                }
                case DISABLE -> {
                    require(sections != previous && !extended && !IrisShaderProviderHolder.isActive() && !sections.hasShadowPass(),
                        "disable: sections not rebuilt in the default layout");
                    require(irisPasses.sum() == 0 && defaultPasses.sum() > 0, "disable: terrain passes " + counters());
                    final FrameChecks.Result off = checkFrame("off-after", false);
                    boolean same = true;
                    for (int c = 0; c < 3; c++) same &= Math.abs(off.centre()[c] - offFrame.centre()[c]) <= 4;
                    requireFrame(same, "off frame did not return: centre " + Arrays.toString(offFrame.centre()) + " -> " + Arrays.toString(off.centre()));
                    shot(mc, "ir4-off-after");
                    Iris.getIrisConfig().setShaderPackName(INVALID_PACK);
                    Iris.toggleShaders(mc, true);
                    next(Step.INVALID);
                }
                case INVALID -> {
                    requireFrame(Iris.getPipelineManager().getPipelineNullable() instanceof FixedFunctionWorldRenderingPipeline
                        && !extended && !IrisShaderProviderHolder.isActive(), "invalid pack did not fall back to the ordinary terrain renderer");
                    final FrameChecks.Result invalid = checkFrame("invalid-fallback", false);
                    requireFrame(Arrays.equals(invalid.centre(), offFrame.centre()), "invalid pack changed the off-frame centre");
                    IrisGlChecks.noError();
                    shot(mc, "ir5-invalid-fallback");
                    previous = sections;
                    Files.write(OPTIONS, List.of("IR3_TINT=0.75", "IR5_VIEW=0"));
                    Iris.getIrisConfig().setShaderPackName(PACK);
                    Iris.toggleShaders(mc, true);
                    next(Step.RECOVER);
                }
                case RECOVER -> {
                    requireFrame(Iris.getPipelineManager().getPipelineNullable() instanceof DeferredWorldRenderingPipeline
                        && sections != previous && extended && IrisShaderProviderHolder.isActive(), "valid pipeline did not recover after rejected pack");
                    final FrameChecks.Result recovered = checkFrame("recovery", true);
                    requireFrame(Arrays.equals(recovered.centre(), onFrame.centre()), "recovery changed the original shaded centre");
                    IrisGlChecks.noError();
                    shot(mc, "ir5-recovery");
                    previous = sections;
                    Iris.toggleShaders(mc, false);
                    next(Step.RECOVER_OFF);
                }
                case RECOVER_OFF -> {
                    requireFrame(sections != previous && !extended && !IrisShaderProviderHolder.isActive(), "recovery off did not rebuild the default sections");
                    final FrameChecks.Result off = checkFrame("recovery-off", false);
                    requireFrame(Arrays.equals(off.centre(), offFrame.centre()), "off frame did not return after rejected pack and recovery");
                    IrisGlChecks.noError();
                    finish();
                }
                default -> finish();
            }
        }

        /** Logs a probed frame; a shaded one must show the check pack's terrain -> render targets -> composite -> final chain. */
        private FrameChecks.Result checkFrame(String label, boolean shadedFrame) {
            final FrameChecks.Result f = frame;
            LOG.info("IR5 FRAME {}: events={} gbufferId={} materials={} normal={} directions={} mainFramebuffer={} size={}x{} depth={}x{} depthVersion={} generation={} centre={} finalMarker={} compositeMarker={}",
                label, f.events(), f.gbufferId(), f.materials(), Arrays.toString(f.gbufferNormal()), f.normalDirections(), f.mainFramebuffer(),
                f.width(), f.height(), f.depthWidth(), f.depthHeight(), f.depthVersion(), f.generation(), Arrays.toString(f.centre()),
                Arrays.toString(f.finalMarker()), Arrays.toString(f.compositeMarker()));
            requireFrame(f.width() == f.depthWidth() && f.height() == f.depthHeight(), label + ": depth dimensions do not match colour");
            final List<String> order = f.events().stream().map(e -> e.substring(0, e.indexOf('@'))).toList();
            requireFrame(order.equals(FRAME_ORDER), label + ": frame order " + order);
            if (!shadedFrame) return f;
            final int beginFramebuffer = Integer.parseInt(f.events().get(0).substring(f.events().get(0).indexOf('@') + 1));
            final String last = f.events().get(f.events().size() - 1);
            final int finalFramebuffer = Integer.parseInt(last.substring(last.indexOf('@') + 1));
            requireFrame(beginFramebuffer != f.mainFramebuffer(), label + ": world begin left Minecraft's framebuffer bound");
            requireFrame(finalFramebuffer == f.mainFramebuffer(), label + ": final pass left framebuffer " + finalFramebuffer + " bound");
            requireFrame(Arrays.equals(f.finalMarker(), new int[]{255, 0, 255, 255}), label + ": final marker " + Arrays.toString(f.finalMarker()));
            requireFrame(Arrays.equals(f.compositeMarker(), new int[]{0, 255, 255, 255}), label + ": composite marker " + Arrays.toString(f.compositeMarker()));
            final Set<Integer> expected = FrameChecks.idsAlongView();
            requireFrame(expected.contains(f.gbufferId()), label + ": colortex1 ID " + f.gbufferId() + " is not a block on the view ray " + expected);
            return f;
        }

        private void next(Step step) {
            this.step = step;
            ticks = 0;
            settled = 0;
            probing = false;
            frame = null;
            resetCounters();
        }

        /** Uses the actual uniform suppliers and player hands; restores the stacks before the next world frame. */
        private void checkHeldItems(Minecraft mc) {
            final ItemStack main = mc.player.getHeldItemMainhand(), off = mc.player.getHeldItemOffhand();
            try {
                for (boolean oldHandLight : new boolean[]{false, true}) {
                    final Map<String, IntSupplier> values = new HashMap<>();
                    final UniformHolder holder = (UniformHolder) Proxy.newProxyInstance(UniformHolder.class.getClassLoader(),
                        new Class<?>[]{UniformHolder.class}, (proxy, method, args) -> {
                            if (!method.getName().equals("uniform1i")) throw new UnsupportedOperationException(method.getName());
                            values.put((String) args[1], (IntSupplier) args[2]);
                            return proxy;
                        });
                    final FrameUpdateNotifier notifier = new FrameUpdateNotifier();
                    IdMapUniforms.addIdMapUniforms(notifier, holder, Iris.getCurrentPack().orElseThrow().getIdMap(), oldHandLight);
                    mc.player.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);
                    mc.player.setHeldItem(EnumHand.OFF_HAND, ItemStack.EMPTY);
                    notifier.onNewFrame();
                    requireFrame(values.get("heldItemId").getAsInt() == -1 && values.get("heldItemId2").getAsInt() == -1
                        && values.get("heldBlockLightValue").getAsInt() == 0 && values.get("heldBlockLightValue2").getAsInt() == 0,
                        "empty-hand uniforms, oldHandLight=" + oldHandLight);
                    mc.player.setHeldItem(EnumHand.MAIN_HAND, new ItemStack(Blocks.TORCH));
                    mc.player.setHeldItem(EnumHand.OFF_HAND, new ItemStack(Items.DIAMOND_SWORD));
                    notifier.onNewFrame();
                    requireFrame(values.get("heldItemId2").getAsInt() == 601 && values.get("heldBlockLightValue").getAsInt() == 14
                        && values.get("heldBlockLightValue2").getAsInt() == 0, "native offhand ID / main-hand light");
                    mc.player.setHeldItem(EnumHand.MAIN_HAND, ItemStack.EMPTY);
                    mc.player.setHeldItem(EnumHand.OFF_HAND, new ItemStack(Blocks.GLOWSTONE));
                    notifier.onNewFrame();
                    requireFrame(values.get("heldItemId").getAsInt() == -1 && values.get("heldBlockLightValue").getAsInt() == (oldHandLight ? 15 : 0)
                        && values.get("heldBlockLightValue2").getAsInt() == 15, "offhand light with empty main hand, oldHandLight=" + oldHandLight);
                }
                LOG.info("IR5 held-item uniforms checked: empty hands, offhand ID601, torch14, glowstone15, oldHandLight=false/true");
            } finally {
                mc.player.setHeldItem(EnumHand.MAIN_HAND, main);
                mc.player.setHeldItem(EnumHand.OFF_HAND, off);
            }
        }

        private void shot(Minecraft mc, String name) {
            ScreenShotHelper.saveScreenshot(mc.gameDir, name + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        private void finish() {
            step = Step.DONE;
            ChunkBuilderMeshingTask.USE_NEW_BLOCK_RENDERER = originalFast;
            final Minecraft mc = Minecraft.getMinecraft();
            if (originalWidth > 0 && (mc.displayWidth != originalWidth || mc.displayHeight != originalHeight)) mc.resize(originalWidth, originalHeight);
            try {
                if (ownsOptions) Files.deleteIfExists(OPTIONS);
                if (Iris.getIrisConfig().areShadersEnabled()) Iris.toggleShaders(Minecraft.getMinecraft(), false);
                if (originalPack != null) Iris.getIrisConfig().setShaderPackName(originalPack);
                Iris.getIrisConfig().save();
            } catch (IOException e) {
                failed.add("restore shader config: " + e);
            }
            LOG.info("IR5 FRAME END: failures={} {}", frameFailed.size(), frameFailed);
            LOG.info("IR4 WORLD END: failures={} {}", failed.size(), failed);
        }
    }

    private TerrainWorldChecks() {}
}
