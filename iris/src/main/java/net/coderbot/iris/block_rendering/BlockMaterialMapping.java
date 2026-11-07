package net.coderbot.iris.block_rendering;

import com.gtnewhorizons.angelica.rendering.celeritas.BlockRenderLayer;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.coderbot.iris.shaderpack.materialmap.BlockEntry;
import net.coderbot.iris.shaderpack.materialmap.BlockRenderType;
import net.coderbot.iris.shaderpack.materialmap.NamespacedId;
import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;

/** Resolves shader material declarations against the actual Minecraft 1.12.2 registry and states. */
public class BlockMaterialMapping {
    public record BlockIdMaps(Reference2ObjectMap<Block, Int2IntMap> blockMetaMap,
                              NbtConditionalIdMap<Block> tileEntityMap,
                              Reference2IntMap<IBlockState> stateMap,
                              NbtConditionalIdMap<IBlockState> stateNbtMap) {}

    // Kept for metadata-only callers until IR4 switches meshing to the actual state.
    public static final int SNOWY_META_BIT = 1 << 16;
    public static final int DOUBLE_PLANT_TOP_BIT = 0x8;
    public static final int WILDCARD_META_KEY = 1 << 30;

    public static BlockIdMaps createBlockIdMaps(Int2ObjectMap<List<BlockEntry>> properties) {
        Reference2ObjectMap<Block, Int2IntMap> metaIds = new Reference2ObjectOpenHashMap<>();
        Reference2IntMap<IBlockState> stateIds = new Reference2IntOpenHashMap<>();
        stateIds.defaultReturnValue(-1);
        NbtConditionalIdMap<Block> blockNbt = new NbtConditionalIdMap<>();
        NbtConditionalIdMap<IBlockState> stateNbt = new NbtConditionalIdMap<>();
        properties.forEach((id, entries) -> {
            for (BlockEntry entry : entries) {
                Block block = resolveBlockOrNull(entry.id());
                if (block == null) continue;
                for (IBlockState state : block.getBlockState().getValidStates()) {
                    if (!matches(state, entry)) continue;
                    if (entry.hasNbtProperties()) {
                        stateNbt.addCondition(state, entry.nbtProperties(), id, entry.metas());
                    } else {
                        stateIds.putIfAbsent(state, id.intValue());
                    }
                }
                if (entry.hasNbtProperties()) {
                    if (!entry.hasStateProperties()) blockNbt.addCondition(block, entry.nbtProperties(), id, entry.metas());
                    continue;
                }
                Int2IntMap metas = metaIds.computeIfAbsent(block, ignored -> {
                    Int2IntMap map = new Int2IntOpenHashMap(); map.defaultReturnValue(-1); return map;
                });
                // Items and older block/meta callers have no actual-state context. Project only
                // states reconstructible from metadata; do not merge distinct actual properties.
                for (IBlockState state : block.getBlockState().getValidStates()) {
                    if (matches(state, entry)) addMeta(block, block.getMetaFromState(state), entry, id, metas);
                }
            }
        });
        return new BlockIdMaps(metaIds, blockNbt, stateIds, stateNbt);
    }

    private static void addMeta(Block block, int meta, BlockEntry entry, int id, Int2IntMap matches) {
        IBlockState state;
        try { state = block.getStateFromMeta(meta); }
        catch (IllegalArgumentException rejected) { return; }
        if (matches(state, entry)) matches.putIfAbsent(meta, id);
    }

    private static boolean matches(IBlockState state, BlockEntry entry) {
        if (!entry.metas().isEmpty() && !entry.metas().contains(state.getBlock().getMetaFromState(state))) return false;
        for (Map.Entry<String, String> filter : entry.stateProperties().entrySet()) {
            IProperty<?> property = state.getBlock().getBlockState().getProperty(filter.getKey());
            if (property == null || !Arrays.asList(filter.getValue().split(",")).contains(valueName(state, property))) return false;
        }
        return true;
    }

    private static <T extends Comparable<T>> String valueName(IBlockState state, IProperty<T> property) {
        return property.getName(state.getValue(property));
    }

    public static Map<Block, BlockRenderLayer> createBlockTypeMap(Map<NamespacedId, BlockRenderType> properties) {
        Map<Block, BlockRenderLayer> layers = new Reference2ReferenceOpenHashMap<>();
        properties.forEach((id, type) -> {
            Block block = resolveBlockOrNull(id);
            if (block != null && type != null) layers.put(block, switch (type) {
                case SOLID -> BlockRenderLayer.SOLID;
                case CUTOUT -> BlockRenderLayer.CUTOUT;
                case CUTOUT_MIPPED -> BlockRenderLayer.CUTOUT_MIPPED;
                case TRANSLUCENT -> BlockRenderLayer.TRANSLUCENT;
            });
        });
        return layers;
    }

    public static NbtConditionalIdMap<NamespacedId> createNamespacedNbtMap(Int2ObjectMap<List<BlockEntry>> entries) {
        NbtConditionalIdMap<NamespacedId> map = new NbtConditionalIdMap<>();
        entries.forEach((id, list) -> {
            for (BlockEntry entry : list) if (entry.hasNbtProperties()) {
                map.addCondition(entry.id(), entry.nbtProperties(), id, entry.metas());
            }
        });
        return map;
    }

    public static int resolveId(Int2IntMap metas, int meta) {
        int id = metas.get(meta);
        return id != -1 ? id : metas.get(WILDCARD_META_KEY | (meta & SNOWY_META_BIT));
    }

    private static Block resolveBlockOrNull(NamespacedId id) {
        ResourceLocation name = new ResourceLocation(id.getNamespace(), id.getName());
        return Block.REGISTRY.containsKey(name) ? Block.REGISTRY.getObject(name) : null;
    }
}
