package net.coderbot.iris.uniforms;

import net.minecraft.world.biome.Biome;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class VanillaBiomeList {
    public static class BiomeEntry {
        public final Biome biome;
        public final String name;

        public BiomeEntry(Biome biome, String name) {
            this.biome = biome;
            this.name = name;
        }
    }

    private static final List<BiomeEntry> VANILLA_BIOMES = createVanillaBiomeList();

    private static List<BiomeEntry> createVanillaBiomeList() {
        final List<BiomeEntry> biomes = new ArrayList<>();

        // Vanilla biomes from Biome static fields (IDs 0-39)
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.OCEAN, "OCEAN"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.PLAINS, "PLAINS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.DESERT, "DESERT"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.EXTREME_HILLS, "EXTREME_HILLS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.FOREST, "FOREST"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.TAIGA, "TAIGA"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.SWAMPLAND, "SWAMPLAND"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.RIVER, "RIVER"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.HELL, "HELL"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.SKY, "SKY"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.FROZEN_OCEAN, "FROZEN_OCEAN"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.FROZEN_RIVER, "FROZEN_RIVER"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.ICE_PLAINS, "ICE_PLAINS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.ICE_MOUNTAINS, "ICE_MOUNTAINS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.MUSHROOM_ISLAND, "MUSHROOM_ISLAND"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.MUSHROOM_ISLAND_SHORE, "MUSHROOM_ISLAND_SHORE"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.BEACH, "BEACH"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.DESERT_HILLS, "DESERT_HILLS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.FOREST_HILLS, "FOREST_HILLS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.TAIGA_HILLS, "TAIGA_HILLS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.EXTREME_HILLS_EDGE, "EXTREME_HILLS_EDGE"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.JUNGLE, "JUNGLE"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.JUNGLE_HILLS, "JUNGLE_HILLS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.JUNGLE_EDGE, "JUNGLE_EDGE"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.DEEP_OCEAN, "DEEP_OCEAN"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.STONE_BEACH, "STONE_BEACH"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.COLD_BEACH, "COLD_BEACH"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.BIRCH_FOREST, "BIRCH_FOREST"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.BIRCH_FOREST_HILLS, "BIRCH_FOREST_HILLS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.ROOFED_FOREST, "ROOFED_FOREST"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.COLD_TAIGA, "COLD_TAIGA"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.COLD_TAIGA_HILLS, "COLD_TAIGA_HILLS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.REDWOOD_TAIGA, "MEGA_TAIGA"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.REDWOOD_TAIGA_HILLS, "MEGA_TAIGA_HILLS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.EXTREME_HILLS_WITH_TREES, "EXTREME_HILLS_PLUS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.SAVANNA, "SAVANNA"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.SAVANNA_PLATEAU, "SAVANNA_PLATEAU"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.MESA, "MESA"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.MESA_ROCK, "MESA_PLATEAU_F"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.MESA_CLEAR_ROCK, "MESA_PLATEAU"));

        // Modern End biome variants (1.9+) - all map to the single End biome in 1.7.10
        // This allows shaders expecting these constants to work
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.SKY, "THE_END"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.SKY, "SMALL_END_ISLANDS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.SKY, "END_MIDLANDS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.SKY, "END_HIGHLANDS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.SKY, "END_BARRENS"));

        // Modern biome variants (1.20+)
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.JUNGLE, "BIOME_SPARSE_JUNGLE"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.MUSHROOM_ISLAND, "BIOME_MUSHROOM_FIELDS"));
        biomes.add(new BiomeEntry(net.minecraft.init.Biomes.SWAMPLAND, "BIOME_MANGROVE_SWAMP"));

        return Collections.unmodifiableList(biomes);
    }

    /**
     * Returns the cached list of all vanilla biomes with their shader-friendly names.
     * The list is immutable and created once during class initialization.
     */
    public static List<BiomeEntry> getVanillaBiomes() {
        return VANILLA_BIOMES;
    }
}
