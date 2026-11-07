package net.coderbot.iris.shaderpack;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.coderbot.iris.shaderpack.materialmap.BlockEntry;
import net.coderbot.iris.shaderpack.materialmap.NamespacedId;
import net.minecraft.block.Block;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class LegacyIdMap {

	/**
	 * Uses native numeric block IDs when block.properties is absent, as in Minecraft 1.12.2.
	 */
	public static void addLegacyValues(Int2ObjectMap<List<BlockEntry>> blockIdMap) {
		for (net.minecraft.util.ResourceLocation location : Block.REGISTRY.getKeys()) {
            String name = location.toString();

			final Block block = (Block) Block.REGISTRY.getObject(location);
			if (block == null) {
				continue;
			}

			final int id = Block.getIdFromBlock(block);
			if (id <= 0) {
				continue;
			}

			final BlockEntry entry = new BlockEntry(new NamespacedId(name), Collections.emptySet());

			blockIdMap.computeIfAbsent(id, k -> new ArrayList<>()).add(entry);
		}
	}
}
