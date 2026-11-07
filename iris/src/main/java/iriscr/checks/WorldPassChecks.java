package iriscr.checks;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMPrograms;
import com.gtnewhorizons.angelica.rendering.RenderingState;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.List;
import java.util.ArrayList;
import net.coderbot.iris.Iris;
import net.coderbot.iris.pipeline.DeferredWorldRenderingPipeline;
import net.coderbot.iris.layer.GbufferPrograms;
import net.coderbot.iris.pipeline.ShadowRenderer;
import net.irisshaders.iris.api.v0.IrisApi;

/** Records actual GLSM submissions after program resolution, including native arrays, VBOs and foreign programs. */
public final class WorldPassChecks {
    private static final boolean ENABLED = Boolean.getBoolean("iriscr.checkIr6") || Boolean.getBoolean("iriscr.checkIr7");
    private static final Map<String, Long> draws = new LinkedHashMap<>();
    private static final Map<String, Set<Integer>> programs = new LinkedHashMap<>();
    private static final Map<String, Set<Integer>> framebuffers = new LinkedHashMap<>();
    private static long foreignDraws;
    private static final List<String> failures = new ArrayList<>();

    public record Snapshot(Map<String, Long> draws, Map<String, Set<Integer>> programs,
                           Map<String, Set<Integer>> framebuffers, long foreignDraws, List<String> failures) {}

    public static void submitted() {
        if (!ENABLED || !RenderingState.INSTANCE.isRenderingWorld() || !IrisApi.getInstance().isShaderPackInUse()) return;
        final String phase = ShadowRenderer.ACTIVE ? "SHADOW" : GbufferPrograms.getCurrentPhase().name();
        draws.merge(phase, 1L, Long::sum);
        programs.computeIfAbsent(phase, key -> new LinkedHashSet<>()).add(GLSMPrograms.getActiveProgram());
        framebuffers.computeIfAbsent(phase, key -> new LinkedHashSet<>()).add(GLSMFramebuffer.getDrawFramebuffer());
        final var active = Iris.getPipelineManager().getPipelineNullable();
        final boolean modProgram = active instanceof DeferredWorldRenderingPipeline pipeline && pipeline.isModProgramOverridden();
        if (GLStateManager.isForeignDraw() || modProgram) foreignDraws++;
        else if (active instanceof DeferredWorldRenderingPipeline pipeline && pipeline.shouldOverrideShaders()) {
            final int expectedProgram = pipeline.getActivePassProgramId();
            final int expectedFramebuffer = pipeline.getActivePassFramebufferId();
            final int actualProgram = GLSMPrograms.getActiveProgram(), actualFramebuffer = GLSMFramebuffer.getDrawFramebuffer();
            if ((expectedProgram > 0 && expectedProgram != actualProgram) || (expectedFramebuffer >= 0 && expectedFramebuffer != actualFramebuffer)) {
                final String failure = phase + " program=" + actualProgram + "/" + expectedProgram + " framebuffer=" + actualFramebuffer + "/" + expectedFramebuffer;
                if (failures.size() < 32 && !failures.contains(failure)) failures.add(failure);
            }
        }
    }

    public static void reset() {
        draws.clear(); programs.clear(); framebuffers.clear(); foreignDraws = 0; failures.clear();
    }

    public static Snapshot snapshot() {
        return new Snapshot(Map.copyOf(draws), copy(programs), copy(framebuffers), foreignDraws, List.copyOf(failures));
    }

    private static Map<String, Set<Integer>> copy(Map<String, Set<Integer>> source) {
        final Map<String, Set<Integer>> result = new LinkedHashMap<>();
        source.forEach((key, value) -> result.put(key, Set.copyOf(value)));
        return Map.copyOf(result);
    }

    private WorldPassChecks() {}
}
