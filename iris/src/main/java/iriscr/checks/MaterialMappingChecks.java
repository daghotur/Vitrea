package iriscr.checks;

import static iriscr.checks.IrisGlChecks.require;

import com.gtnewhorizons.angelica.rendering.celeritas.BlockRenderLayer;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntFunction;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.coderbot.iris.block_rendering.BlockMaterialMapping;
import net.coderbot.iris.block_rendering.BlockRenderingSettings;
import net.coderbot.iris.block_rendering.NbtConditionalIdMap;
import net.coderbot.iris.gl.shader.StandardMacros;
import net.coderbot.iris.shaderpack.IdMap;
import net.coderbot.iris.shaderpack.LegacyIdMap;
import net.coderbot.iris.shaderpack.materialmap.NamespacedId;
import net.coderbot.iris.shaderpack.materialmap.PropertiesTokenizer;
import net.coderbot.iris.uniforms.EntityIdHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.EntityLightningBolt;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.passive.EntityCow;
import net.minecraft.entity.passive.EntityPig;
import net.minecraft.block.BlockDoublePlant;
import net.minecraft.block.BlockGrass;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.irisshaders.iris.api.v0.item.IrisItemLightProvider;

/** Checks material declarations against the native block registry after FML initialization. */
public final class MaterialMappingChecks {
    public static void run(IdMap source) {
        require(StandardMacros.getMcVersion().equals("11202"), "native MC_VERSION");
        var ids = BlockMaterialMapping.createBlockIdMaps(source.getBlockProperties());
        require(ids.stateMap().getInt(Blocks.STONE.getStateFromMeta(1)) == 101, "granite variant");
        require(ids.stateMap().getInt(Blocks.STONE.getStateFromMeta(3)) == 102, "diorite variant");
        require(ids.stateMap().getInt(Blocks.STONE.getStateFromMeta(5)) == 900, "declaration order lost before broad entry");
        require(ids.stateMap().getInt(Blocks.STONE.getDefaultState()) == 100, "broad entry fallback");
        require(!ids.stateMap().containsValue(111) && !ids.stateMap().containsValue(112), "invalid property/value became wildcard");
        require(ids.stateMap().getInt(Blocks.PLANKS.getStateFromMeta(0)) == 103, "oak property list");
        require(ids.stateMap().getInt(Blocks.PLANKS.getStateFromMeta(2)) == 103, "birch property list");
        require(ids.stateMap().getInt(Blocks.PLANKS.getStateFromMeta(1)) == -1, "spruce incorrectly matched list");
        var snowy = Blocks.GRASS.getDefaultState().withProperty(BlockGrass.SNOWY, true);
        var plain = Blocks.GRASS.getDefaultState().withProperty(BlockGrass.SNOWY, false);
        require(ids.stateMap().getInt(snowy) == 104 && ids.stateMap().getInt(plain) == 105, "non-metadata snowy property collapsed");
        require(Blocks.GRASS.getMetaFromState(snowy) == Blocks.GRASS.getMetaFromState(plain), "fixture must exercise same-metadata states");
        require(ids.stateMap().getInt(Blocks.DOUBLE_PLANT.getDefaultState().withProperty(
            BlockDoublePlant.HALF, BlockDoublePlant.EnumBlockHalf.UPPER)) == 106, "upper plant state");
        require(ids.stateMap().getInt(Blocks.DOUBLE_PLANT.getDefaultState().withProperty(
            BlockDoublePlant.HALF, BlockDoublePlant.EnumBlockHalf.LOWER)) == 107, "lower plant state");
        require(ids.stateMap().getInt(Blocks.LOG.getStateFromMeta(4)) == 108, "x-axis log");
        require(ids.stateMap().getInt(Blocks.LOG.getStateFromMeta(0)) == -1, "y-axis log incorrectly matched");
        require(ids.stateMap().getInt(Blocks.WOOL.getStateFromMeta(14)) == 113, "numeric metadata filter");
        require(ids.stateMap().getInt(Blocks.WOOL.getStateFromMeta(0)) == -1, "metadata filter became wildcard");
        require(ids.stateMap().getInt(Blocks.AIR.getDefaultState()) == -1, "unknown block resolved to registry default air");
        require(ids.stateMap().getInt(Blocks.DIRT.getDefaultState()) == -1, "wrong MC_VERSION property branch");
        require(BlockMaterialMapping.resolveId(ids.blockMetaMap().get(Blocks.STONE), 3) == 102, "metadata projection");
        require(BlockMaterialMapping.createBlockTypeMap(source.getBlockRenderTypeMap()).get(Blocks.STONE)
            == BlockRenderLayer.TRANSLUCENT, "native layer declaration");

        BlockRenderingSettings settings = new BlockRenderingSettings();
        settings.setBlockStateMatches(ids.stateMap(), ids.stateNbtMap());
        settings.setBlockNbtMap(ids.tileEntityMap());
        NBTTagCompound nbt = new NBTTagCompound(); nbt.setString("tag", "yes");
        require(settings.getBlockId(snowy, nbt) == 115, "state-filtered NBT match");
        require(settings.getBlockId(plain, nbt) == 105, "state-filtered NBT leaked to other state");
        nbt.setString("tag", "no"); require(settings.getBlockId(snowy, nbt) == 104, "NBT mismatch fallback");
        require(settings.getBlockId(snowy, null) == 104, "no NBT snapshot fallback");
        require(settings.isReloadRequired(), "changed material mapping must request remesh");

        require(source.getEntityIdMap().getInt(new NamespacedId("minecraft:wither_skeleton")) == 501, "native wither skeleton id");
        require(source.getEntityIdMap().getInt(new NamespacedId("minecraft:skeleton")) == 502, "native skeleton id");
        require(source.getEntityIdMap().getInt(new NamespacedId("minecraft:donkey")) == 504, "native donkey id");
        require(source.getEntityNbtEntries().isEmpty(), "1.7.10 entity aliases/NBT must not be synthesized");
        require(source.getItemIdMap().getInt(new NamespacedId("minecraft:diamond_sword")) == 601, "native item id");
        var legacy = new Int2ObjectLinkedOpenHashMap<java.util.List<net.coderbot.iris.shaderpack.materialmap.BlockEntry>>();
        LegacyIdMap.addLegacyValues(legacy);
        var fallback = BlockMaterialMapping.createBlockIdMaps(legacy);
        require(fallback.stateMap().getInt(Blocks.EMERALD_BLOCK.getDefaultState()) == 133, "numeric fallback wrapped to signed byte");
        entityIds();
    }

    /** Uses native Forge registry entries and entity-serialized NBT, including the display-list identity path. */
    private static void entityIds() {
        final BlockRenderingSettings settings = BlockRenderingSettings.INSTANCE;
        final Object2IntFunction<NamespacedId> previousIds = settings.getEntityIds();
        final NbtConditionalIdMap<NamespacedId> previousNbt = settings.getEntityNbtMap();
        final Object2IntOpenHashMap<NamespacedId> ids = new Object2IntOpenHashMap<>();
        ids.defaultReturnValue(-1);
        ids.put(new NamespacedId("minecraft:pig"), 301);
        ids.put(new NamespacedId("minecraft:cow"), 302);
        ids.put(new NamespacedId("minecraft:item"), 303);
        ids.put(new NamespacedId("minecraft:lightning_bolt"), 304);
        ids.put(new NamespacedId("minecraft:current_player"), 305);
        ids.put(new NamespacedId("minecraft:zombie_villager_converting"), 306);
        final EntityPig pig = new EntityPig(null);
        final EntityCow cow = new EntityCow(null);
        final EntityItem item = new EntityItem(null, 0, 0, 0, new ItemStack(Items.DIAMOND));
        final Entity lightning = new EntityLightningBolt(null, 0, 0, 0, true);
        try {
            settings.setEntityNbtMap(null);
            settings.setEntityIds(ids);
            require(EntityIdHelper.getEntityId(pig) == 301 && EntityIdHelper.getEntityId(pig) == 301, "native pig registry ID/cache");
            require(EntityIdHelper.getEntityId(cow) == 302, "native cow registry ID");
            require(EntityIdHelper.getEntityId(item) == 303, "native item entity registry ID");
            require(EntityIdHelper.getEntityId(lightning) == 304, "lightning fallback ID");
            final EntityIdHelper.EntityIdentity pigIdentity = EntityIdHelper.snapshot(pig);
            require(new NamespacedId("minecraft:pig").equals(pigIdentity.registeredName()) && pigIdentity.resolve() == 301,
                "snapshot retains native entity registry name");
            require(EntityIdHelper.snapshot(cow).resolve() == 302 && EntityIdHelper.snapshot(item).resolve() == 303,
                "cow/item snapshot IDs");
            final NbtConditionalIdMap<NamespacedId> conditions = new NbtConditionalIdMap<>();
            conditions.addCondition(new NamespacedId("minecraft:item"),
                java.util.Map.of("Item.id", new PropertiesTokenizer.NbtValue("minecraft:diamond", true)), 307, null);
            settings.setEntityNbtMap(conditions);
            final EntityIdHelper.EntityIdentity itemIdentity = EntityIdHelper.snapshot(item);
            final NBTTagCompound nbt = item.writeToNBT(new NBTTagCompound());
            final EntityIdHelper.EntityIdentity nbtIdentity = new EntityIdHelper.EntityIdentity(
                itemIdentity.type(), itemIdentity.registeredName(), false, false, nbt);
            require(nbtIdentity.resolve() == 307, "native item entity NBT conditional ID");
            require(new EntityIdHelper.EntityIdentity(pigIdentity.type(), pigIdentity.registeredName(), true, false, null).resolve() == 305,
                "current-player special ID");
            require(new EntityIdHelper.EntityIdentity(pigIdentity.type(), pigIdentity.registeredName(), false, true, null).resolve() == 306,
                "converting-villager special ID");
            final Object2IntOpenHashMap<NamespacedId> replacement = new Object2IntOpenHashMap<>();
            replacement.defaultReturnValue(-1);
            replacement.put(new NamespacedId("minecraft:pig"), 308);
            settings.setEntityIds(replacement);
            require(EntityIdHelper.getEntityId(pig) == 308 && pigIdentity.resolve() == 308, "entity map replacement invalidates cache");
        } finally {
            settings.setEntityNbtMap(previousNbt);
            settings.setEntityIds(previousIds);
            EntityIdHelper.getEntityId(pig);
        }
    }

    /** Exercises the actual Item mixin after FML, including ItemAir and modded subclasses. */
    public static void itemLight() {
        for (Item item : Item.REGISTRY) {
            require(item instanceof IrisItemLightProvider, "item lacks light provider: " + item.getRegistryName());
        }
        require(((IrisItemLightProvider) ItemStack.EMPTY.getItem()).getLightEmission(null, ItemStack.EMPTY) == 0, "empty-hand light");
        require(((IrisItemLightProvider) Items.DIAMOND_SWORD).getLightEmission(null, new ItemStack(Items.DIAMOND_SWORD)) == 0,
            "non-block item light");
        final ItemStack torch = new ItemStack(Blocks.TORCH);
        require(((IrisItemLightProvider) torch.getItem()).getLightEmission(null, torch) == 14, "torch block light");
        final ItemStack glowstone = new ItemStack(Blocks.GLOWSTONE);
        require(((IrisItemLightProvider) glowstone.getItem()).getLightEmission(null, glowstone) == 15, "glowstone block light");
    }
    private MaterialMappingChecks() {}
}
