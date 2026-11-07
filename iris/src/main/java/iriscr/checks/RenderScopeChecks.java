package iriscr.checks;

import com.gtnewhorizons.angelica.glsm.GLSMPrograms;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.coderbot.iris.gbuffer_overrides.matching.SpecialCondition;
import net.coderbot.iris.layer.GbufferPrograms;
import net.coderbot.iris.pipeline.HandRenderer;
import net.coderbot.iris.pipeline.ShadowRenderer;
import net.coderbot.iris.pipeline.WorldRenderingPhase;
import net.coderbot.iris.uniforms.CapturedRenderingState;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import org.jetbrains.annotations.Nullable;

/** Opt-in observations at real object/hand renderer boundaries, including nested state restoration. */
public final class RenderScopeChecks {
    public static final boolean ENABLED = Boolean.getBoolean("iriscr.checkWorld") || Boolean.getBoolean("iriscr.checkIr6") || Boolean.getBoolean("iriscr.checkIr7");
    private static final Map<String, Long> calls = new LinkedHashMap<>();
    private static final Map<String, Set<Integer>> entityIds = new LinkedHashMap<>();
    private static final Map<String, Set<Integer>> blockIds = new LinkedHashMap<>();
    private static final Map<String, Set<Integer>> itemIds = new LinkedHashMap<>();
    private static final Map<String, Set<Integer>> programs = new LinkedHashMap<>();
    private static final List<String> failures = new ArrayList<>();

    public record Snapshot(Map<String, Long> calls, Map<String, Set<Integer>> entityIds, Map<String, Set<Integer>> blockIds,
                           Map<String, Set<Integer>> itemIds, Map<String, Set<Integer>> programs, List<String> failures) {}

    public record State(int entity, int block, int item, float red, float green, float blue, float alpha,
                        WorldRenderingPhase overridePhase, SpecialCondition special, Boolean translucency) {}

    @Nullable
    public static State before() {
        if (!ENABLED) return null;
        final CapturedRenderingState state = CapturedRenderingState.INSTANCE;
        final var colour = state.getCurrentEntityColor();
        return new State(state.getCurrentRenderedEntity(), state.getCurrentRenderedBlockEntity(), state.getCurrentRenderedItem(),
            colour.x, colour.y, colour.z, colour.w, GbufferPrograms.getOverridePhase(), GbufferPrograms.getSpecialCondition(),
            GbufferPrograms.getDeclaredTranslucency());
    }

    public static void observed(String kind, WorldRenderingPhase expectedPhase) {
        if (!ENABLED) return;
        final String key = (ShadowRenderer.ACTIVE ? "shadow/" : "world/") + kind;
        calls.merge(key, 1L, Long::sum);
        final CapturedRenderingState state = CapturedRenderingState.INSTANCE;
        entityIds.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(state.getCurrentRenderedEntity());
        blockIds.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(state.getCurrentRenderedBlockEntity());
        itemIds.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(state.getCurrentRenderedItem());
        programs.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(GLSMPrograms.getActiveProgram());
        if (GbufferPrograms.getCurrentPhase() != expectedPhase) fail(key + " phase=" + GbufferPrograms.getCurrentPhase() + " expected=" + expectedPhase);
    }

    public static void hand(String source, EnumHand hand, ItemStack stack, boolean selected) {
        if (!ENABLED || !HandRenderer.INSTANCE.isActive()) return;
        final boolean solid = HandRenderer.INSTANCE.isRenderingSolid();
        final String key = "hand/" + (solid ? "solid/" : "translucent/") + hand + "/" + source;
        calls.merge(key + (selected ? "/render" : "/skip"), 1L, Long::sum);
        if (selected && solid == HandRenderer.INSTANCE.isItemTranslucent(stack)) fail(key + " selected the wrong hand pass");
    }

    public static void restored(String kind, @Nullable State before) {
        if (before != null && !before.equals(before())) fail(kind + " left renderer IDs/colour/phase/special/translucency changed");
    }

    private static void fail(String message) {
        if (failures.size() < 32) failures.add(message);
    }

    public static void reset() {
        calls.clear(); entityIds.clear(); blockIds.clear(); itemIds.clear(); programs.clear(); failures.clear();
    }

    public static Snapshot snapshot() {
        return new Snapshot(Map.copyOf(calls), copy(entityIds), copy(blockIds), copy(itemIds), copy(programs), List.copyOf(failures));
    }

    private static Map<String, Set<Integer>> copy(Map<String, Set<Integer>> source) {
        final Map<String, Set<Integer>> result = new LinkedHashMap<>();
        source.forEach((key, value) -> result.put(key, Set.copyOf(value)));
        return Map.copyOf(result);
    }

    private RenderScopeChecks() {}
}
