package iriscr.checks;

import com.google.common.util.concurrent.ListenableFuture;
import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProviderHolder;
import com.gtnewhorizons.angelica.rendering.celeritas.iris.IrisExtendedChunkVertexType;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import net.coderbot.iris.Iris;
import net.coderbot.iris.celeritas.IrisTerrainPass;
import net.coderbot.iris.pipeline.DeferredWorldRenderingPipeline;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.passive.EntityCow;
import net.minecraft.entity.passive.EntityChicken;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.client.event.GuiScreenEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.BufferUtils;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

/** An opt-in native integrated-server scene. Counters describe renderer boundaries, not GPU draw calls. */
public final class RealPackWorldChecks {
    private static final boolean ENABLED = Boolean.getBoolean("iriscr.checkIr7");
    private static final Logger LOG = LogManager.getLogger("iriscr-checks");
    private static final String PACK = "ComplementaryReimagined_r5.8.1.zip";
    private static final List<String> failures = new ArrayList<>();

    public static void start() {
        if (ENABLED) MinecraftForge.EVENT_BUS.register(new Driver());
    }

    private enum Step { WAIT, SETUP, OFF, ON, SUN_MOVED, RELOAD, RESOURCE, GUI, GUI_FILTER, GUI_CLOSED, NETHER, OVERWORLD, DISABLE, OFF_AFTER, CLEANUP, DONE }

    public static final class Driver {
        private Step step = Step.WAIT;
        private int ticks;
        private ListenableFuture<?> task;
        private UUID playerId;
        private String originalPack;
        private boolean originalShaders;
        private int clouds, particles, view;
        private final Map<BlockPos, SavedBlock> saved = new HashMap<>();
        private final List<UUID> entities = new ArrayList<>();
        private BlockPos origin;
        private double oldX, oldY, oldZ, oldMotionX, oldMotionY, oldMotionZ;
        private float oldFallDistance;
        private float oldYaw, oldPitch;
        private int oldDimension;
        private ItemStack oldMain, oldOff;
        private boolean oldRain, oldThunder, oldNoGravity, oldDayCycle;
        private int guiFrames;
        private Object jeiOverlay;
        private String originalJeiFilter;
        private int oldRainTime, oldThunderTime;
        private boolean sceneReady, settingsSaved, shadowArmed;
        private long oldTime;
        private byte[] offPixels, originalPackOptions;
        private boolean packOptionsSaved, packOptionsExisted;
        private ShadowPassChecks.Result shadowWithCaster;
        private int onGeneration;
        private Object offSections, onSections, beforeDimensionPipeline;

        @SubscribeEvent
        public void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END || step == Step.DONE) return;
            Minecraft mc = Minecraft.getMinecraft();
            if (++ticks > 2400) { fail(step + " timed out"); if (step == Step.CLEANUP) complete(mc); else finish(mc); return; }
            try {
                if (task != null) {
                    if (!task.isDone()) return;
                    try { task.get(); } finally { task = null; }
                }
                if (step == Step.WAIT) {
                    if (mc.player == null || mc.world == null || mc.getIntegratedServer() == null) return;
                    if (mc.player.dimension != 0 || !"bench".equals(mc.getIntegratedServer().getFolderName())) {
                        fail("fixture requires the dedicated bench Overworld integrated server"); finish(mc); return;
                    }
                    Path options = Iris.getShaderpacksDirectory().resolve(PACK + ".txt");
                    packOptionsExisted = Files.exists(options);
                    if (packOptionsExisted) originalPackOptions = Files.readAllBytes(options);
                    packOptionsSaved = true;
                    Files.deleteIfExists(options); // Load the archive defaults; restore the exact prior bytes at cleanup.
                    LOG.info("IR7 WORLD requires the smoke runner's whole-bench snapshot and restoration even on crash; local cleanup is best effort");
                    playerId = mc.player.getUniqueID();
                    originalPack = Iris.getIrisConfig().getShaderPackName().orElse("");
                    originalShaders = Iris.getIrisConfig().areShadersEnabled();
                    settingsSaved = true;
                    clouds = mc.gameSettings.clouds; particles = mc.gameSettings.particleSetting; view = mc.gameSettings.thirdPersonView;
                    mc.gameSettings.clouds = 2; mc.gameSettings.particleSetting = 0; mc.gameSettings.thirdPersonView = 0;
                    if (originalShaders) Iris.toggleShaders(mc, false);
                    task = mc.getIntegratedServer().addScheduledTask(() -> setup(mc));
                    next(Step.SETUP);
                    return;
                }
                if (step == Step.SETUP) { next(Step.OFF); return; }
                if (step == Step.CLEANUP) { complete(mc); return; }
                if (mc.player == null || mc.world == null) return;
                if (step == Step.NETHER || step == Step.OVERWORLD) {
                    int target = step == Step.NETHER ? -1 : 0;
                    if (mc.player.dimension != target || ticks < 80) return;
                    CeleritasWorldRenderer dimensionRenderer = CeleritasWorldRenderer.instanceNullable();
                    if (dimensionRenderer == null || dimensionRenderer.getRenderSectionManager() == null || !dimensionRenderer.isTerrainRenderComplete()) return;
                    checkPipeline(dimensionRenderer, step.name().toLowerCase());
                    require(Iris.getPipelineManager().getPipelineNullable() != beforeDimensionPipeline, step + " reused previous dimension pipeline");
                    beforeDimensionPipeline = Iris.getPipelineManager().getPipelineNullable();
                    if (step == Step.NETHER) {
                        shot(mc, "ir7-nether");
                        task = mc.getIntegratedServer().addScheduledTask(() -> transfer(mc, 0));
                        next(Step.OVERWORLD);
                    } else {
                        shot(mc, "ir7-overworld");
                        onSections = dimensionRenderer.getRenderSectionManager();
                        Iris.toggleShaders(mc, false);
                        next(Step.DISABLE);
                    }
                    return;
                }
                if (step != Step.OFF && step != Step.DISABLE && step != Step.OFF_AFTER && mc.player.dimension == 0 && origin != null) {
                    mc.world.spawnParticle(EnumParticleTypes.SMOKE_NORMAL, origin.getX() + .5, origin.getY() + 2.0, origin.getZ() + 3.0, 0, .01, 0);
                }
                CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
                if (renderer == null || renderer.getRenderSectionManager() == null || !renderer.isTerrainRenderComplete() || ticks < 120) return;
                switch (step) {
                    case OFF -> {
                        require(!Iris.getIrisConfig().areShadersEnabled(), "off did not disable shaders");
                        shot(mc, "ir7-off");
                        health(mc, "off");
                        offPixels = captureCentre(mc);
                        offSections = renderer.getRenderSectionManager();
                        checkLayout(renderer, false, "off");
                        Iris.clearShaderPackOptionQueue();
                        Iris.getIrisConfig().setShaderPackName(PACK);
                        Iris.toggleShaders(mc, true);
                        resetObservations();
                        next(Step.ON);
                    }
                    case ON -> {
                        ShadowPassChecks.Result shadow = sampleShadow();
                        if (shadow == null) return;
                        shadowWithCaster = shadow;
                        checkShadow("caster present", shadow);
                        checkScopes("on");
                        checkPipeline(renderer, "on");
                        onSections = renderer.getRenderSectionManager();
                        require(onSections != offSections, "enable did not rebuild sections");
                        onGeneration = Iris.getPipelineManager().getVersionCounterForSodiumShaderReload();
                        health(mc, "on");
                        shot(mc, "ir7-on");
                        task = mc.getIntegratedServer().addScheduledTask(() -> mc.getIntegratedServer().getWorld(0).setWorldTime(9000));
                        next(Step.SUN_MOVED);
                    }
                    case SUN_MOVED -> {
                        ShadowPassChecks.Result shadow = sampleShadow();
                        if (shadow == null) return;
                        checkShadow("sun moved", shadow);
                        require(!java.util.Arrays.equals(shadow.modelView(), shadowWithCaster.modelView()), "shadow camera did not respond to sun position");
                        require(shadow.depthHash() != shadowWithCaster.depthHash(), "shadow depth did not respond to sun position");
                        Iris.reload();
                        resetObservations();
                        next(Step.RELOAD);
                    }
                    case RELOAD -> {
                        checkPipeline(renderer, "reload");
                        require(Iris.getPipelineManager().getVersionCounterForSodiumShaderReload() > onGeneration, "reload did not advance generation");
                        checkScopes("reload");
                        shot(mc, "ir7-reload");
                        mc.refreshResources();
                        resetObservations();
                        next(Step.RESOURCE);
                    }
                    case RESOURCE -> {
                        checkPipeline(renderer, "resource reload");
                        checkScopes("resource reload");
                        shot(mc, "ir7-resource-reload");
                        mc.displayGuiScreen(new GuiInventory(mc.player));
                        next(Step.GUI);
                    }
                    case GUI -> {
                        require(inventoryGui(mc.currentScreen) && guiFrames > 0, "inventory GUI did not render");
                        Object runtime = Class.forName("mezz.jei.Internal").getMethod("getRuntime").invoke(null);
                        if (runtime == null) throw new IllegalStateException("JEI runtime unavailable");
                        jeiOverlay = runtime.getClass().getMethod("getItemListOverlay").invoke(runtime);
                        originalJeiFilter = (String) jeiOverlay.getClass().getMethod("getFilterText").invoke(jeiOverlay);
                        require(!((java.util.List<?>) jeiOverlay.getClass().getMethod("getVisibleStacks").invoke(jeiOverlay)).isEmpty(), "JEI overlay has no visible items");
                        jeiOverlay.getClass().getMethod("setFilterText", String.class).invoke(jeiOverlay, "diamond");
                        next(Step.GUI_FILTER);
                    }
                    case GUI_FILTER -> {
                        require("diamond".equals(jeiOverlay.getClass().getMethod("getFilterText").invoke(jeiOverlay)), "JEI search did not retain filter");
                        require(!((java.util.List<?>) jeiOverlay.getClass().getMethod("getVisibleStacks").invoke(jeiOverlay)).isEmpty(), "JEI search shows no visible results");
                        shot(mc, "ir7-jei-search");
                        restoreJei();
                        mc.displayGuiScreen(null);
                        resetObservations();
                        next(Step.GUI_CLOSED);
                    }
                    case GUI_CLOSED -> {
                        require(mc.currentScreen == null, "inventory GUI did not close");
                        checkScopes("after GUI");
                        beforeDimensionPipeline = Iris.getPipelineManager().getPipelineNullable();
                        task = mc.getIntegratedServer().addScheduledTask(() -> transfer(mc, -1));
                        next(Step.NETHER);
                    }
                    case DISABLE -> {
                        require(!Iris.getIrisConfig().areShadersEnabled(), "off after dimension change failed");
                        checkLayout(renderer, false, "disable");
                        require(renderer.getRenderSectionManager() != onSections, "disable did not rebuild sections");
                        task = mc.getIntegratedServer().addScheduledTask(() -> restoreFixtureView(mc));
                        next(Step.OFF_AFTER);
                    }
                    case OFF_AFTER -> {
                        shot(mc, "ir7-off-after");
                        compareOff(offPixels, captureCentre(mc));
                        finish(mc);
                    }
                    default -> { }
                }
            } catch (Throwable e) {
                LOG.error("IR7 WORLD exception in " + step, e);
                fail(step + ": " + e);
                if (step == Step.CLEANUP) complete(mc); else finish(mc);
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void guiDraw(GuiScreenEvent.DrawScreenEvent.Post event) {
            if ((step != Step.GUI && step != Step.GUI_FILTER) || !inventoryGui(event.getGui())) return;
            guiFrames++;
            Minecraft mc = Minecraft.getMinecraft();
            int actual = GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            require(actual == mc.getFramebuffer().framebufferObject, "GUI framebuffer " + actual + " expected " + mc.getFramebuffer().framebufferObject);
        }

        private void setup(Minecraft mc) {
            EntityPlayerMP player = mc.getIntegratedServer().getPlayerList().getPlayerByUUID(playerId);
            if (player == null) throw new IllegalStateException("server player missing");
            WorldServer world = player.getServerWorld();
            oldX = player.posX; oldY = player.posY; oldZ = player.posZ; oldYaw = player.rotationYaw; oldPitch = player.rotationPitch;
            oldDimension = player.dimension; oldNoGravity = player.hasNoGravity();
            oldMotionX = player.motionX; oldMotionY = player.motionY; oldMotionZ = player.motionZ; oldFallDistance = player.fallDistance;
            oldMain = player.getHeldItemMainhand().copy(); oldOff = player.getHeldItemOffhand().copy();
            oldTime = world.getWorldTime();
            oldDayCycle = world.getGameRules().getBoolean("doDaylightCycle");
            oldRain = world.getWorldInfo().isRaining(); oldThunder = world.getWorldInfo().isThundering();
            oldRainTime = world.getWorldInfo().getRainTime(); oldThunderTime = world.getWorldInfo().getThunderTime();
            origin = new BlockPos(player.posX, 110, player.posZ);
            validateFixtureVolume(world);
            sceneReady = true;
            world.getGameRules().setOrCreateGameRule("doDaylightCycle", "false");
            for (int x = -5; x <= 5; x++) for (int z = -10; z <= 9; z++) for (int y = -1; y <= 5; y++) {
                BlockPos pos = origin.add(x, y, z);
                remember(world, pos);
                world.setBlockState(pos, y == -1 ? Blocks.STONE.getDefaultState() : Blocks.AIR.getDefaultState(), 3);
            }
            put(world, -3, 0, 5, Blocks.LEAVES.getDefaultState());
            // A contained 3x2 water surface and stained-glass panel, with a light/dark backdrop.
            for (int z = 7; z <= 8; z++) {
                put(world, -5, 0, z, Blocks.GLASS.getDefaultState());
                put(world, -1, 0, z, Blocks.GLASS.getDefaultState());
            }
            for (int x = -4; x <= -2; x++) {
                put(world, x, 0, 6, Blocks.GLASS.getDefaultState());
                put(world, x, 0, 9, Blocks.GLASS.getDefaultState());
                for (int z = 7; z <= 8; z++) put(world, x, 0, z, Blocks.WATER.getDefaultState());
                for (int y = 1; y <= 3; y++) put(world, x, y, 9, Blocks.WOOL.getStateFromMeta((x + y & 1) == 0 ? 0 : 15));
            }
            for (int x = -3; x <= -2; x++) for (int y = 1; y <= 2; y++)
                put(world, x, y, 6, Blocks.STAINED_GLASS.getStateFromMeta(11));
            put(world, 0, 0, 5, Blocks.CHEST.getDefaultState());
            put(world, 1, 0, 5, state("immersiveengineering:metal_device1", 5));
            put(world, 2, 0, 5, state("botania:pool", 0));
            put(world, 3, 0, 5, state("botania:pylon", 0));
            for (int x = -2; x <= 2; x++) for (int y = 0; y < 4; y++) {
                remember(world, origin.add(x, y, -32));
                put(world, x, y, -32, Blocks.GOLD_BLOCK.getDefaultState());
            }
            expectTile(world, 0, "TileEntityChest");
            expectTile(world, 1, "TileEntityChargingStation");
            expectTile(world, 2, "TilePool");
            expectTile(world, 3, "TilePylon");
            EntityPig pig = new EntityPig(world); pig.setNoAI(true); pig.setNoGravity(true); spawn(world, pig, -2, 3);
            EntityCow cow = new EntityCow(world); cow.setNoAI(true); cow.setNoGravity(true); spawn(world, cow, 2, 3);
            EntityChicken chicken = new EntityChicken(world); chicken.setNoAI(true); chicken.setNoGravity(true); spawn(world, chicken, 0, 4);
            spawn(world, new EntityItem(world, 0, 0, 0, new ItemStack(Items.DIAMOND)), -1, 3);
            spawn(world, new EntityItem(world, 0, 0, 0, new ItemStack(Items.APPLE)), 1, 3);
            player.setNoGravity(true);
            player.setHeldItem(EnumHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            player.setHeldItem(EnumHand.OFF_HAND, new ItemStack(Blocks.STAINED_GLASS));
            player.connection.setPlayerLocation(origin.getX() + .5, origin.getY(), origin.getZ() + .5, 0, 5);
            world.setWorldTime(6000);
            world.getWorldInfo().setRaining(true); world.getWorldInfo().setRainTime(6000);
            world.getWorldInfo().setThundering(false);
            LOG.info("IR7 WORLD scene origin={} front=+Z gold caster=32 blocks behind; charging station metadata=5", origin);
        }

        private void validateFixtureVolume(WorldServer world) {
            // Include a one-block margin around both the platform and the distant caster.
            for (int x = -6; x <= 6; x++) for (int z = -33; z <= 10; z++) for (int y = -2; y <= 6; y++) {
                BlockPos pos = origin.add(x, y, z);
                if (!world.isAirBlock(pos) || world.getTileEntity(pos) != null) {
                    throw new IllegalStateException("bench fixture requires isolated air at " + pos);
                }
            }
            boolean precipitation = false;
            for (int x = -5; x <= 5 && !precipitation; x++) for (int z = -5; z <= 5; z++) {
                BlockPos pos = origin.add(x, 0, z);
                var biome = world.getBiome(pos);
                if ((biome.canRain() || biome.getEnableSnow()) && world.getPrecipitationHeight(pos).getY() < origin.getY() + 5) {
                    precipitation = true;
                    break;
                }
            }
            if (!precipitation) throw new IllegalStateException("bench fixture requires an exposed rain/snow-capable biome near " + origin);
        }

        private void restoreFixtureView(Minecraft mc) {
            WorldServer world = mc.getIntegratedServer().getWorld(0);
            EntityPlayerMP player = mc.getIntegratedServer().getPlayerList().getPlayerByUUID(playerId);
            if (player == null || player.dimension != 0) throw new IllegalStateException("fixture player unavailable after dimension test");
            for (int x = -2; x <= 2; x++) for (int y = 0; y < 4; y++) put(world, x, y, -32, Blocks.GOLD_BLOCK.getDefaultState());
            world.setWorldTime(6000);
            player.setNoGravity(true);
            player.motionX = player.motionY = player.motionZ = 0;
            player.connection.setPlayerLocation(origin.getX() + .5, origin.getY(), origin.getZ() + .5, 0, 5);
        }

        private void remember(WorldServer world, BlockPos pos) {
            TileEntity tile = world.getTileEntity(pos);
            saved.put(pos, new SavedBlock(world.getBlockState(pos), tile == null ? null : tile.writeToNBT(new NBTTagCompound())));
        }
        private void put(WorldServer world, int x, int y, int z, IBlockState state) { world.setBlockState(origin.add(x, y, z), state, 3); }
        private IBlockState state(String name, int metadata) {
            Block block = Block.REGISTRY.getObject(new ResourceLocation(name));
            if (block == null || block == Blocks.AIR) throw new IllegalStateException("missing block " + name);
            return block.getStateFromMeta(metadata);
        }
        private void expectTile(WorldServer world, int x, String expected) {
            TileEntity tile = world.getTileEntity(origin.add(x, 0, 5));
            require(tile != null && tile.getClass().getSimpleName().equals(expected), "fixture tile " + expected + " was " + tile);
        }
        private void spawn(WorldServer world, Entity entity, int x, int z) {
            entity.setPosition(origin.getX() + x + .5, origin.getY() + .1, origin.getZ() + z + .5);
            entity.motionX = 0; entity.motionY = 0; entity.motionZ = 0;
            entity.setNoGravity(true);
            if (!world.spawnEntity(entity)) throw new IllegalStateException("could not spawn " + entity);
            entities.add(entity.getUniqueID());
        }
        private void transfer(Minecraft mc, int dimension) {
            EntityPlayerMP p = mc.getIntegratedServer().getPlayerList().getPlayerByUUID(playerId);
            if (p == null) throw new IllegalStateException("server player missing during dimension transfer");
            p.changeDimension(dimension, (world, entity, yaw) -> entity.setPositionAndRotation(origin.getX() + .5, (dimension == -1 ? 180 : origin.getY()), origin.getZ() + .5, 0, 5));
        }
        private void checkLayout(CeleritasWorldRenderer renderer, boolean expected, String label) {
            boolean extended = renderer.getRenderSectionManager().getRenderPassConfiguration().defaultSolidMaterial().pass.vertexType() instanceof IrisExtendedChunkVertexType;
            Minecraft mc = Minecraft.getMinecraft();
            LOG.info("IR7 WORLD {} layout={} provider={} visibleSections={} display={}x{} framebuffer={}x{} generation={}", label,
                extended, IrisShaderProviderHolder.isActive(), renderer.getVisibleChunkCount(), mc.displayWidth, mc.displayHeight,
                mc.getFramebuffer().framebufferWidth, mc.getFramebuffer().framebufferHeight,
                Iris.getPipelineManager().getVersionCounterForSodiumShaderReload());
            require(mc.displayWidth > 0 && mc.displayHeight > 0 && mc.getFramebuffer().framebufferWidth == mc.displayWidth
                && mc.getFramebuffer().framebufferHeight == mc.displayHeight, label + " display/framebuffer dimensions differ");
            require(extended == expected && IrisShaderProviderHolder.isActive() == expected, label + " incorrect terrain layout/provider");
            require(renderer.getVisibleChunkCount() > 0, label + " has no visible terrain sections");
        }
        private void checkPipeline(CeleritasWorldRenderer renderer, String label) {
            checkLayout(renderer, true, label);
            require(Iris.getPipelineManager().getPipelineNullable() instanceof DeferredWorldRenderingPipeline, label + " has no deferred pipeline");
            require(PACK.equals(Iris.getCurrentPackName()) && Iris.getCurrentPack().isPresent(), label + " loaded unexpected pack " + Iris.getCurrentPackName());
            Iris.getCurrentPack().ifPresent(pack -> {
                var values = pack.getShaderPackOptions().getOptionValues();
                require(values.getOptionsChanged() == 0, label + " loaded non-default options: " + values.getOptionsChanged());
                var options = values.getOptionSet().getStringOptions();
                require(options.containsKey("SHADOW_QUALITY") && options.containsKey("ENTITY_SHADOW"), label + " missing expected shadow options");
                if (options.containsKey("SHADOW_QUALITY") && options.containsKey("ENTITY_SHADOW")) {
                    String quality = values.getStringValueOrDefault("SHADOW_QUALITY");
                    String entities = values.getStringValueOrDefault("ENTITY_SHADOW");
                    LOG.info("IR7 WORLD {} default SHADOW_QUALITY={} ENTITY_SHADOW={}", label, quality, entities);
                    require("2".equals(quality) && "1".equals(entities), label + " expected HIGH shadow defaults, got " + quality + "/" + entities);
                }
            });
            LOG.info("IR7 WORLD {} pack={} display={}x{} framebuffer={}x{} generation={}", label, Iris.getCurrentPackName(),
                Minecraft.getMinecraft().displayWidth, Minecraft.getMinecraft().displayHeight,
                Minecraft.getMinecraft().getFramebuffer().framebufferWidth, Minecraft.getMinecraft().getFramebuffer().framebufferHeight,
                Iris.getPipelineManager().getVersionCounterForSodiumShaderReload());
        }
        private void checkScopes(String label) {
            RenderScopeChecks.Snapshot s = RenderScopeChecks.snapshot();
            WorldPassChecks.Snapshot draws = WorldPassChecks.snapshot();
            TerrainWorldChecks.PassSnapshot terrain = TerrainWorldChecks.passSnapshot();
            LOG.info("IR7 WORLD {} terrain pass bindings: {}", label, terrain);
            require(terrain.irisPasses() > 0 && terrain.fallbackWhileActive() == 0, label + " terrain used fallback or had no Iris passes");
            require(terrain.failures().isEmpty(), label + " terrain program/framebuffer/sampler mismatches " + terrain.failures());
            for (IrisTerrainPass pass : List.of(IrisTerrainPass.GBUFFER_SOLID, IrisTerrainPass.GBUFFER_CUTOUT,
                    IrisTerrainPass.GBUFFER_TRANSLUCENT, IrisTerrainPass.SHADOW, IrisTerrainPass.SHADOW_CUTOUT))
                require(terrain.programs().containsKey(pass), label + " missing observed terrain binding " + pass);
            LOG.info("IR7 WORLD {} GPU submissions: {}", label, draws);
            LOG.info("IR7 WORLD {} renderer boundaries: {}", label, s);
            require(draws.failures().isEmpty(), label + " program/framebuffer mismatches " + draws.failures());
            require(s.failures().isEmpty(), label + " scope restoration/phase failures " + s.failures());
            for (String phase : List.of("ENTITIES", "BLOCK_ENTITIES", "HAND_SOLID", "HAND_TRANSLUCENT", "SHADOW")) {
                require(draws.draws().getOrDefault(phase, 0L) > 0, label + " no " + phase + " submissions");
                require(draws.programs().getOrDefault(phase, Set.of()).stream().anyMatch(program -> program != 0), label + " no shader program for " + phase);
            }
            for (String kind : List.of("world/entity", "world/block-entity", "world/item", "shadow/entity"))
                require(s.calls().getOrDefault(kind, 0L) > 0, label + " missing renderer category " + kind);
            require(s.calls().keySet().stream().anyMatch(k -> k.startsWith("hand/solid/MAIN_HAND/") && k.endsWith("/render")), label + " missing solid main hand");
            require(s.calls().keySet().stream().anyMatch(k -> k.startsWith("hand/translucent/OFF_HAND/") && k.endsWith("/render")), label + " missing translucent offhand");
            // Values are from the real archive: its 1.12 entity branch and item.properties, respectively.
            require(s.entityIds().getOrDefault("world/entity", Set.of()).contains(50084), label + " missing rendered chicken ID 50084");
            require(s.entityIds().getOrDefault("shadow/entity", Set.of()).contains(50084), label + " missing shadow chicken ID 50084");
            require(s.itemIds().getOrDefault("world/item", Set.of()).contains(45020), label + " missing rendered diamond item ID 45020");
            require(draws.foreignDraws() > 0, label + " no foreign-program submissions from mod renderers");
        }
        private void resetObservations() { RenderScopeChecks.reset(); WorldPassChecks.reset(); TerrainWorldChecks.resetPassObservations(); }
        private void restoreJei() throws ReflectiveOperationException {
            if (jeiOverlay != null && originalJeiFilter != null) {
                jeiOverlay.getClass().getMethod("setFilterText", String.class).invoke(jeiOverlay, originalJeiFilter);
                originalJeiFilter = null;
            }
        }
        private ShadowPassChecks.Result sampleShadow() {
            if (!shadowArmed) { ShadowPassChecks.arm(false); shadowArmed = true; return null; }
            ShadowPassChecks.Result result = ShadowPassChecks.take();
            if (result != null) shadowArmed = false;
            return result;
        }
        private void checkShadow(String label, ShadowPassChecks.Result result) {
            LOG.info("IR7 WORLD shadow {} resolution={} written={} hash={} IDs={} frustum={} near/far={}/{} modelView={} projection={} restoration={}",
                label, result.resolution(), result.writtenDepthPixels(), result.depthHash(), "not decoded for real pack",
                result.frustumClass(), result.nearBoxVisible(), result.farBoxVisible(),
                java.util.Arrays.toString(result.modelView()), java.util.Arrays.toString(result.projection()), result.restorationFailures());
            require(result.resolution() > 0 && result.writtenDepthPixels() > 0, label + " shadow map empty");
            require(result.restorationFailures().isEmpty(), label + " shadow restoration " + result.restorationFailures());
        }
        private void next(Step next) { step = next; ticks = 0; shadowArmed = false; }
        private byte[] captureCentre(Minecraft mc) {
            final var fb = mc.getFramebuffer();
            final int size = 64;
            if (fb.framebufferWidth < size || fb.framebufferHeight < size) throw new IllegalStateException("off readback framebuffer smaller than 64x64");
            int previousRead = GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int previousBuffer = GLSMQueries.glGetInteger(GL11.GL_READ_BUFFER);
            int framebufferReadBuffer = 0;
            boolean bound = false;
            try {
                GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fb.framebufferObject);
                bound = true;
                framebufferReadBuffer = GLSMQueries.glGetInteger(GL11.GL_READ_BUFFER);
                GLSMFramebuffer.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
                ByteBuffer data = BufferUtils.createByteBuffer(size * size * 4);
                GLSMFramebuffer.glReadPixels((fb.framebufferWidth - size) / 2, (fb.framebufferHeight - size) / 2,
                    size, size, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, data);
                byte[] pixels = new byte[data.remaining()];
                data.get(pixels);
                return pixels;
            } finally {
                if (bound) GLSMFramebuffer.glReadBuffer(framebufferReadBuffer);
                GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
                GLSMFramebuffer.glReadBuffer(previousBuffer);
            }
        }

        private void health(Minecraft mc, String label) {
            byte[] data = captureCentre(mc);
            long sum = 0, sumSquares = 0;
            int min = 255, max = 0;
            for (int i = 0; i < data.length; i += 4) for (int c = 0; c < 3; c++) {
                int v = data[i + c] & 255; sum += v; sumSquares += v * v; min = Math.min(min, v); max = Math.max(max, v);
            }
            double mean = (double) sum / (data.length / 4 * 3);
            LOG.info("IR7 WORLD {} centre luminance proxy RGB mean={} min={} max={} sumSquares={}", label, mean, min, max, sumSquares);
            require(mean > 3 && mean < 252 && max > min, label + " centre readback is black, white, or uniform");
        }
        private void compareOff(byte[] before, byte[] after) {
            if (before == null || after.length != before.length) {
                fail("off frame comparison missing baseline");
                return;
            }
            long difference = 0, brightnessBefore = 0, brightnessAfter = 0;
            int changed = 0, pixels = before.length / 4;
            for (int i = 0; i < before.length; i += 4) {
                int pixelDifference = 0;
                for (int c = 0; c < 3; c++) {
                    int a = before[i + c] & 255, b = after[i + c] & 255;
                    brightnessBefore += a; brightnessAfter += b;
                    pixelDifference += Math.abs(a - b);
                }
                difference += pixelDifference;
                if (pixelDifference > 3 * 64) changed++;
            }
            double mean = (double) difference / (pixels * 3);
            double changedFraction = (double) changed / pixels;
            double beforeMean = (double) brightnessBefore / (pixels * 3);
            double afterMean = (double) brightnessAfter / (pixels * 3);
            LOG.info("IR7 WORLD off centre 64x64 RGB meanBefore={} meanAfter={} meanAbsDiff={} fractionPixelsDiffOver64={}; tolerances 12 and 0.15 account for weather/entities", beforeMean, afterMean, mean, changedFraction);
            require(beforeMean > 3 && afterMean > 3, "off centre readback is nearly black");
            require(mean <= 12 && changedFraction <= 0.15, "off centre readback changed beyond tolerance: mean=" + mean + " fraction=" + changedFraction);
        }

        private void shot(Minecraft mc, String name) {
            ScreenShotHelper.saveScreenshot(mc.gameDir, name + ".png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }

        private boolean inventoryGui(GuiScreen screen) {
            return screen instanceof GuiInventory || screen instanceof GuiContainerCreative;
        }
        private void finish(Minecraft mc) {
            if (step == Step.CLEANUP || step == Step.DONE) return;
            try { restoreJei(); } catch (ReflectiveOperationException e) { fail("restore JEI filter: " + e); }
            if (inventoryGui(mc.currentScreen)) mc.displayGuiScreen(null);
            if (sceneReady && mc.getIntegratedServer() != null) {
                task = mc.getIntegratedServer().addScheduledTask(() -> cleanup(mc));
                next(Step.CLEANUP);
            } else complete(mc);
        }
        private void cleanup(Minecraft mc) {
            EntityPlayerMP p = mc.getIntegratedServer().getPlayerList().getPlayerByUUID(playerId);
            WorldServer world = mc.getIntegratedServer().getWorld(0);
            if (p != null && p.dimension != oldDimension) p.changeDimension(oldDimension, (w, e, yaw) -> e.setPositionAndRotation(oldX, oldY, oldZ, oldYaw, oldPitch));
            p = mc.getIntegratedServer().getPlayerList().getPlayerByUUID(playerId);
            if (p != null) {
                p.connection.setPlayerLocation(oldX, oldY, oldZ, oldYaw, oldPitch);
                p.setNoGravity(oldNoGravity); p.motionX = oldMotionX; p.motionY = oldMotionY; p.motionZ = oldMotionZ; p.fallDistance = oldFallDistance;
                p.setHeldItem(EnumHand.MAIN_HAND, oldMain); p.setHeldItem(EnumHand.OFF_HAND, oldOff);
            }
            for (UUID id : entities) { Entity entity = world.getEntityFromUuid(id); if (entity != null) entity.setDead(); }
            for (Map.Entry<BlockPos, SavedBlock> entry : saved.entrySet()) {
                BlockPos pos = entry.getKey(); SavedBlock old = entry.getValue();
                world.setBlockState(pos, old.state(), 3);
                if (old.tile() != null) { TileEntity tile = world.getTileEntity(pos); if (tile != null) { tile.readFromNBT(old.tile()); tile.markDirty(); } }
            }
            world.setWorldTime(oldTime);
            world.getGameRules().setOrCreateGameRule("doDaylightCycle", Boolean.toString(oldDayCycle));
            world.getWorldInfo().setRaining(oldRain); world.getWorldInfo().setRainTime(oldRainTime);
            world.getWorldInfo().setThundering(oldThunder); world.getWorldInfo().setThunderTime(oldThunderTime);
        }
        private void complete(Minecraft mc) {
            step = Step.DONE;
            try { restoreJei(); } catch (ReflectiveOperationException e) { fail("restore JEI filter: " + e); }
            if (inventoryGui(mc.currentScreen)) mc.displayGuiScreen(null);
            if (settingsSaved) { mc.gameSettings.clouds = clouds; mc.gameSettings.particleSetting = particles; mc.gameSettings.thirdPersonView = view; }
            try {
                if (settingsSaved && Iris.getIrisConfig().areShadersEnabled()) Iris.toggleShaders(mc, false);
            } catch (Exception e) { fail("disable test shader pack: " + e); }
            try { restorePackOptions(); } catch (Exception e) { fail("test pack options restore: " + e); }
            try {
                Iris.clearShaderPackOptionQueue();
                if (settingsSaved) {
                    if (originalPack != null) Iris.getIrisConfig().setShaderPackName(originalPack);
                    if (originalShaders) Iris.toggleShaders(mc, true);
                    Iris.getIrisConfig().save();
                }
            } catch (Exception e) { fail("shader config restore: " + e); }
            // Reloading the original pack can rewrite this file, so preserve its exact bytes again.
            try { restorePackOptions(); } catch (Exception e) { fail("test pack options final restore: " + e); }
            LOG.info("IR7 WORLD END: failures={} {}", failures.size(), failures);
        }

        private void restorePackOptions() throws java.io.IOException {
            if (!packOptionsSaved) return;
            Path options = Iris.getShaderpacksDirectory().resolve(PACK + ".txt");
            if (packOptionsExisted) Files.write(options, originalPackOptions);
            else Files.deleteIfExists(options);
        }
    }
    private record SavedBlock(IBlockState state, NBTTagCompound tile) {}
    private static synchronized void require(boolean value, String message) { if (!value) fail(message); }
    private static synchronized void fail(String message) {
        if (!failures.contains(message)) { failures.add(message); LOG.error("IR7 WORLD FAIL: {}", message); }
    }
    private RealPackWorldChecks() {}
}
