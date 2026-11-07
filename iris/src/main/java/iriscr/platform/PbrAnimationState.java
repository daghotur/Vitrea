package iriscr.platform;

import net.minecraft.client.resources.data.AnimationMetadataSection;

/** Converts native animation schedules to elapsed ticks, including different PBR frame lengths and cycle times. */
public final class PbrAnimationState {
    public record Position(int frame, int tick) {}

    public static long elapsed(AnimationMetadataSection metadata, int frame, int tick) {
        long elapsed = tick;
        for (int i = 0; i < frame; i++) elapsed += duration(metadata, i);
        return elapsed;
    }

    /** Reconstructs elapsed time including completed base cycles and any initial frame offset. */
    public static long elapsed(AnimationMetadataSection metadata, int frame, int tick, long advancedTicks) {
        long cycle = 0;
        for (int i = 0; i < metadata.getFrameCount(); i++) cycle += duration(metadata, i);
        if (cycle <= 0) throw new IllegalArgumentException("Empty base animation schedule");
        final long offset = Math.floorMod(elapsed(metadata, frame, tick) - Math.floorMod(advancedTicks, cycle), cycle);
        return advancedTicks + offset;
    }

    public static Position at(AnimationMetadataSection metadata, long elapsed) {
        long cycle = 0;
        for (int i = 0; i < metadata.getFrameCount(); i++) cycle += duration(metadata, i);
        if (cycle <= 0) throw new IllegalArgumentException("Empty PBR animation schedule");
        long tick = Math.floorMod(elapsed, cycle);
        int frame = 0;
        while (tick >= duration(metadata, frame)) tick -= duration(metadata, frame++);
        return new Position(frame, (int) tick);
    }

    private static int duration(AnimationMetadataSection metadata, int frame) {
        final int duration = metadata.getFrameTimeSingle(frame);
        if (duration <= 0) throw new IllegalArgumentException("PBR animation frame duration must be positive");
        return duration;
    }

    private PbrAnimationState() {}
}
