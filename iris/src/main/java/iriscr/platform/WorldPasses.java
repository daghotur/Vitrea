package iriscr.platform;

import net.coderbot.iris.Iris;
import net.coderbot.iris.pipeline.WorldRenderingPhase;
import net.coderbot.iris.pipeline.WorldRenderingPipeline;

/** Saves and restores the enclosing native world phase around calls that may cancel or throw. */
public final class WorldPasses {
    public static WorldRenderingPhase begin(WorldRenderingPhase phase) {
        final WorldRenderingPipeline pipeline = Iris.getPipelineManager().getPipelineNullable();
        final WorldRenderingPhase previous = pipeline.getPhase();
        pipeline.setPhase(phase);
        return previous;
    }

    public static void end(WorldRenderingPhase previous) {
        Iris.getPipelineManager().getPipelineNullable().setPhase(previous);
    }

    public static int cloudQuality(int vanilla) {
        return switch (Iris.getPipelineManager().getPipelineNullable().getCloudSetting()) {
            case FAST -> 1;
            case FANCY -> 2;
            case OFF -> 0;
            default -> vanilla;
        };
    }

    private WorldPasses() {}
}
