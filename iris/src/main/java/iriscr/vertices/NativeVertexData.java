package iriscr.vertices;

import com.gtnewhorizons.angelica.glsm.ffp.InstancedAttribs;
import com.gtnewhorizons.angelica.rendering.BlockMaterialAttribute;
import com.gtnewhorizons.angelica.rendering.StateAwareTessellator;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.coderbot.iris.uniforms.CapturedRenderingState;
import org.jetbrains.annotations.Nullable;

/** Tracks write-time object/material attribution without changing Minecraft's vertex layouts. */
public final class NativeVertexData {
    private final LongArrayList entityIds = new LongArrayList();
    private final IntArrayList materialIds = new IntArrayList();
    private final IntArrayList states = new IntArrayList();
    private final IntArrayList overrides = new IntArrayList();
    private short override = -1;
    private boolean appliedAo, noDirectionalShading;
    public boolean celeritasMeshing;

    public record Snapshot(long[] entityIds, int[] materialIds, int[] states, int[] overrides) {}

    public void capture(int vertices) {
        capture(vertices, true);
    }

    public void captureMeshing(int vertices) {
        capture(vertices, false);
    }

    private void capture(int vertices, boolean objects) {
        final CapturedRenderingState state = objects ? CapturedRenderingState.INSTANCE : null;
        final long ids = objects
            ? InstancedAttribs.packEntityInfo(state.getCurrentRenderedEntity(), state.getCurrentRenderedBlockEntity(), state.getCurrentRenderedItem())
            : InstancedAttribs.packEntityInfo(-1, 0, 0);
        final int material = override == StateAwareTessellator.UNMAPPED_SHADER_BLOCK_ID ? -1
            : override == -1 ? objects ? BlockMaterialAttribute.currentId() : -1 : override;
        final int flags = (appliedAo ? StateAwareTessellator.RENDERED_WITH_VANILLA_AO : 0)
            | (noDirectionalShading ? StateAwareTessellator.NO_DIRECTIONAL_SHADING : 0);
        while (entityIds.size() < vertices) {
            entityIds.add(ids);
            materialIds.add(material);
            states.add(flags);
            overrides.add(override);
        }
    }

    public int size() { return entityIds.size(); }
    public long entityIds(int vertex) { return entityIds.getLong(vertex); }
    public int materialId(int vertex) { return materialIds.getInt(vertex); }
    public int[] states() { return states.elements(); }
    public int[] overrides() { return overrides.elements(); }
    public void setAppliedAo(boolean value) { appliedAo = value; }
    public void setNoDirectionalShading(boolean value) { noDirectionalShading = value; }
    public void setOverride(short id) { override = id; }
    public short override() { return override; }

    public void reset() {
        entityIds.clear(); materialIds.clear(); states.clear(); overrides.clear();
        override = -1;
        appliedAo = false;
        noDirectionalShading = false;
    }

    public Snapshot snapshot() {
        return new Snapshot(entityIds.toLongArray(), materialIds.toIntArray(), states.toIntArray(), overrides.toIntArray());
    }

    public void restore(@Nullable Snapshot snapshot) {
        reset();
        if (snapshot == null) return;
        entityIds.addElements(0, snapshot.entityIds());
        materialIds.addElements(0, snapshot.materialIds());
        states.addElements(0, snapshot.states());
        overrides.addElements(0, snapshot.overrides());
    }

    /** Uses the exact permutation Arrays.sort produced for Minecraft's transparent quads. */
    public void sort(Object[] order) {
        if (entityIds.size() != order.length * 4) return;
        final Snapshot old = snapshot();
        for (int q = 0; q < order.length; q++) {
            final int source = ((Integer) order[q]) * 4;
            for (int v = 0; v < 4; v++) {
                final int target = q * 4 + v, at = source + v;
                entityIds.set(target, old.entityIds()[at]);
                materialIds.set(target, old.materialIds()[at]);
                states.set(target, old.states()[at]);
                overrides.set(target, old.overrides()[at]);
            }
        }
    }
}
