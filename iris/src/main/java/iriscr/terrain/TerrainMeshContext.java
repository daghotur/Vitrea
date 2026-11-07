package iriscr.terrain;

import com.gtnewhorizons.angelica.rendering.celeritas.BlockRenderLayer;
import com.gtnewhorizons.angelica.rendering.celeritas.iris.BlockRenderContext;
import com.gtnewhorizons.angelica.rendering.celeritas.iris.IrisExtendedChunkVertexType;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.Map;
import net.coderbot.iris.block_rendering.BlockRenderingSettings;
import net.coderbot.iris.vertices.ExtendedDataHelper;
import net.minecraft.block.Block;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.BlockStaticLiquid;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildBuffers;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.impl.render.terrain.compile.ChunkBufferBuilder;
import org.taumc.celeritas.impl.render.terrain.compile.VintageChunkBuildContext;

/**
 * Iris block data of one chunk build context. The fast renderer encodes quads while a block renders; the BufferBuilder
 * fallback is converted after the whole section walk, so each block's quad range is recorded with its data and
 * replayed quad by quad.
 */
public final class TerrainMeshContext {
    /** first vertex, end vertex, block ID, flags */
    private static final int RUN_INTS = 4;
    private static final int OVERRIDE_BIT = 1 << 17;
    private static final net.minecraft.util.BlockRenderLayer[] VANILLA_LAYERS = new net.minecraft.util.BlockRenderLayer[BlockRenderLayer.values().length];

    static {
        for (BlockRenderLayer layer : BlockRenderLayer.values()) VANILLA_LAYERS[layer.ordinal()] = net.minecraft.util.BlockRenderLayer.valueOf(layer.name());
    }

    public final BlockRenderContext block = new BlockRenderContext();
    private final IntArrayList[] runs = new IntArrayList[VintageChunkBuildContext.LAYERS.length];
    private boolean active;
    @Nullable private Map<Block, BlockRenderLayer> layerOverrides;
    private long worldTick;

    @Nullable private BufferBuilder blockBuffer;
    @Nullable private IBlockAccess sectionAccess;
    private int blockLayer, blockStart;
    private boolean blockOverride;

    @Nullable private IntArrayList converting;
    private int convertingRun, convertingQuad, convertedQuads;

    public TerrainMeshContext() {
        for (int i = 0; i < runs.length; i++) runs[i] = new IntArrayList();
    }

    /** Called before a section's block walk; data is only produced for the Iris layout. */
    public void beginSection(ChunkBuildBuffers buffers) {
        reset();
        active = buffers.getRenderPassConfiguration().defaultSolidMaterial().pass.vertexType() instanceof IrisExtendedChunkVertexType;
        layerOverrides = active ? BlockRenderingSettings.INSTANCE.getBlockTypeIds() : null;
        final WorldClient world = Minecraft.getMinecraft().world;
        worldTick = world != null ? world.getTotalWorldTime() : 0L;
    }

    public boolean isActive() {
        return active;
    }

    /** The layer a shader pack assigns to the block, which replaces all of the block's own layers. */
    @Nullable
    public net.minecraft.util.BlockRenderLayer layerOverride(Block block) {
        return packLayer(layerOverrides, block);
    }

    @Nullable
    public static net.minecraft.util.BlockRenderLayer packLayer(@Nullable Map<Block, BlockRenderLayer> overrides, Block block) {
        if (overrides == null) return null;
        final BlockRenderLayer layer = overrides.get(block);
        return layer != null ? VANILLA_LAYERS[layer.ordinal()] : null;
    }

    public void beginBlock(IBlockState state, BlockPos pos, IBlockAccess access, BufferBuilder buffer) {
        if (blockBuffer != null) throw new IllegalStateException("Iris terrain block " + pos + " started inside another block");
        blockBuffer = buffer;
        sectionAccess = access;
        blockLayer = ((ChunkBufferBuilder) buffer).getLayer().ordinal();
        blockStart = buffer.getVertexCount();
        blockOverride = layerOverride(state.getBlock()) != null;
        // BlockRendererDispatcher replaces this with the actual state it renders
        describe(state, access, pos);
    }

    /** The state BlockRendererDispatcher renders, after getActualState. */
    public void actualState(IBlockState state, IBlockAccess access, BlockPos pos) {
        if (blockBuffer != null) describe(state, access, pos);
    }

    private void describe(IBlockState state, IBlockAccess access, BlockPos pos) {
        final boolean fluid = state.getMaterial().isLiquid();
        block.set(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, materialId(state, access, pos, worldTick),
            fluid ? ExtendedDataHelper.FLUID_RENDER_TYPE : ExtendedDataHelper.BLOCK_RENDER_TYPE, state.getLightValue(access, pos));
    }

    public boolean blockOverridesLayer() {
        return blockBuffer != null && blockOverride;
    }

    /** Records the quads the block wrote to the BufferBuilder, with the data they are converted with. */
    public void endBlock() {
        if (blockBuffer == null) return;
        final int end = blockBuffer.getVertexCount();
        if (end > blockStart) {
            if ((end - blockStart) % 4 != 0) {
                throw new IllegalStateException("Block wrote " + (end - blockStart) + " vertices, not whole quads");
            }
            final IntArrayList list = runs[blockLayer];
            list.add(blockStart);
            list.add(end);
            list.add(block.blockId);
            list.add(block.localPosX | block.localPosY << 4 | block.localPosZ << 8 | (block.renderType & 1) << 12
                | (block.lightValue & 15) << 13 | (blockOverride ? OVERRIDE_BIT : 0));
        }
        blockBuffer = null;
        block.reset();
    }

    /** The recorded block ranges must cover the layer's BufferBuilder exactly, quad for quad. */
    public void beginConversion(int layer, int quads) {
        if (!active) return;
        final IntArrayList list = runs[layer];
        int covered = 0;
        for (int i = 0; i < list.size(); i += RUN_INTS) {
            if (list.getInt(i) != covered) throw new IllegalStateException("Layer " + layer + " has quads outside any block at vertex " + covered);
            covered = list.getInt(i + 1);
        }
        if (covered != quads * 4) throw new IllegalStateException("Layer " + layer + " holds " + quads + " quads, blocks recorded " + covered / 4);
        converting = list;
        convertingRun = 0;
        convertingQuad = 0;
    }

    /**
     * Arms the block context for the next converted quad.
     *
     * @return whether the quad's block has a shader-pack layer, which sprite transparency must not downgrade
     */
    public boolean nextQuad() {
        final IntArrayList list = converting;
        if (list == null) return false;
        int base = convertingRun * RUN_INTS;
        while (convertingQuad * 4 >= list.getInt(base + 1)) {
            convertingRun++;
            base += RUN_INTS;
        }
        final int flags = list.getInt(base + 3);
        block.set(flags & 15, flags >> 4 & 15, flags >> 8 & 15, list.getInt(base + 2), flags >> 12 & 1, flags >> 13 & 15);
        convertingQuad++;
        convertedQuads++;
        return (flags & OVERRIDE_BIT) != 0;
    }

    public void endConversion() {
        converting = null;
        block.reset();
    }

    public int convertedQuads() {
        return convertedQuads;
    }

    /** The section snapshot the walk rendered from, once a block has rendered. */
    @Nullable
    public IBlockAccess sectionAccess() {
        return sectionAccess;
    }

    public void reset() {
        for (IntArrayList list : runs) list.clear();
        blockBuffer = null;
        sectionAccess = null;
        converting = null;
        convertedQuads = 0;
        active = false;
        layerOverrides = null;
        block.reset();
    }

    /** Native material ID of the rendered state; NBT conditions read the block entity, cached as Angelica does. */
    public static int materialId(IBlockState state, IBlockAccess access, BlockPos pos, long worldTick) {
        final BlockRenderingSettings settings = BlockRenderingSettings.INSTANCE;
        int id;
        if (settings.hasNbtConditions(state)) {
            final long key = BlockRenderingSettings.packBlockPos(pos.getX(), pos.getY(), pos.getZ());
            id = BlockRenderingSettings.getCachedTeNbtId(key, worldTick);
            if (id == BlockRenderingSettings.CACHE_MISS) {
                final TileEntity tileEntity = access.getTileEntity(pos);
                id = settings.getBlockId(state, tileEntity != null ? tileEntity.writeToNBT(new NBTTagCompound()) : null);
                BlockRenderingSettings.cacheTeNbtId(key, id, worldTick);
            }
        } else {
            id = settings.getBlockId(state, null);
        }
        final Material material = state.getMaterial();
        if (id == -1 && state.getBlock() instanceof BlockLiquid && (material == Material.WATER || material == Material.LAVA)) {
            // Packs often list only one of a liquid's still/flowing blocks; the other must not flicker to no ID
            final Block other = state.getBlock() instanceof BlockStaticLiquid
                ? BlockLiquid.getFlowingBlock(material) : BlockLiquid.getStaticBlock(material);
            if (other != state.getBlock()) {
                id = settings.getBlockId(other.getDefaultState().withProperty(BlockLiquid.LEVEL, state.getValue(BlockLiquid.LEVEL)), null);
            }
        }
        return id;
    }
}
