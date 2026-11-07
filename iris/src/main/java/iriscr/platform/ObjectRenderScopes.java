package iriscr.platform;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnewhorizons.angelica.glsm.GLSMAttribStack;
import com.gtnewhorizons.angelica.glsm.GLSMPrograms;
import com.gtnewhorizons.angelica.glsm.StateSet;
import com.gtnewhorizons.angelica.rendering.BlockMaterialAttribute;
import iriscr.checks.RenderScopeChecks;
import net.coderbot.iris.Iris;
import net.coderbot.iris.block_rendering.BlockRenderingSettings;
import net.coderbot.iris.gbuffer_overrides.matching.SpecialCondition;
import net.coderbot.iris.layer.GbufferPrograms;
import net.coderbot.iris.pipeline.DeferredWorldRenderingPipeline;
import net.coderbot.iris.pipeline.WorldRenderingPhase;
import net.coderbot.iris.uniforms.CapturedRenderingState;
import net.coderbot.iris.uniforms.EntityIdHelper;
import net.coderbot.iris.uniforms.ItemIdManager;
import net.coderbot.iris.uniforms.ItemMaterialHelper;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import org.jetbrains.annotations.Nullable;

/** Native renderer scopes own IDs and phase overrides, and restore the caller even after renderer exceptions. */
public final class ObjectRenderScopes {
    public static boolean active() {
        return ItemIdManager.isWorldRenderActive();
    }

    public static Scope entity(Entity entity) {
        final Scope scope = new Scope("entity", WorldRenderingPhase.ENTITIES, StateSet.BLEND, EntityIdHelper.isLightningBolt(entity) ? SpecialCondition.LIGHTNING : null);
        try {
            CapturedRenderingState.INSTANCE.setCurrentRenderedEntity(entity);
            CapturedRenderingState.INSTANCE.setCurrentBlockEntity(0);
            CapturedRenderingState.INSTANCE.setCurrentEntityColor(0, 0, 0, 0);
            scope.observed();
            return scope;
        } catch (Throwable failure) {
            scope.close();
            throw failure;
        }
    }

    public static Scope blockEntity(TileEntity tile) {
        final Scope scope = new Scope("block-entity", WorldRenderingPhase.BLOCK_ENTITIES, StateSet.BLEND, null);
        try {
            int id = -1;
            if (tile != null && tile.hasWorld()) {
                IBlockState state = tile.getWorld().getBlockState(tile.getPos());
                try {
                    state = state.getActualState(tile.getWorld(), tile.getPos());
                } catch (Exception ignored) {
                    // Native BlockRendererDispatcher also retains the ordinary state on actual-state failure.
                }
                final BlockRenderingSettings settings = BlockRenderingSettings.INSTANCE;
                final NBTTagCompound nbt = settings.hasNbtConditions(state) ? tile.writeToNBT(new NBTTagCompound()) : null;
                id = settings.getBlockId(state, nbt);
            }
            CapturedRenderingState.INSTANCE.setCurrentEntityAndItem(0, 0);
            CapturedRenderingState.INSTANCE.setCurrentBlockEntity(Math.max(0, id));
            CapturedRenderingState.INSTANCE.setCurrentEntityColor(0, 0, 0, 0);
            BlockMaterialAttribute.setResolved(id);
            scope.observed();
            return scope;
        } catch (Throwable failure) {
            scope.close();
            throw failure;
        }
    }

    public static Scope item(ItemStack stack) {
        final Scope scope = new Scope("item", null, StateSet.CUTOUT, null);
        try {
            GbufferPrograms.setCutoutDefaults();
            ItemIdManager.setItemId(stack);
            if (!stack.isEmpty() && stack.getItem() instanceof ItemBlock) {
                BlockMaterialAttribute.setResolved(ItemMaterialHelper.getBlockMaterialId(stack));
            }
            scope.observed();
            return scope;
        } catch (Throwable failure) {
            scope.close();
            throw failure;
        }
    }

    public static Scope blockEntityBatch() {
        final Scope scope = new Scope("block-entity-batch", WorldRenderingPhase.BLOCK_ENTITIES, StateSet.BLEND, null);
        try {
            scope.observed();
            return scope;
        } catch (Throwable failure) {
            scope.close();
            throw failure;
        }
    }

    public static Scope special(SpecialCondition special) {
        final Scope scope = new Scope(special.name().toLowerCase(java.util.Locale.ROOT), null, StateSet.BLEND, special);
        try {
            CapturedRenderingState.INSTANCE.setCurrentRenderedItem(0);
            scope.observed();
            return scope;
        } catch (Throwable failure) {
            scope.close();
            throw failure;
        }
    }

    public static final class Scope implements AutoCloseable {
        private final String kind;
        private final WorldRenderingPhase phase;
        private final boolean hasPhase;
        private final boolean hasSpecial;
        private final int stateDepth;
        @Nullable private final RenderScopeChecks.State before;

        private Scope(String kind, @Nullable WorldRenderingPhase phase, StateSet states, @Nullable SpecialCondition special) {
            this.kind = kind;
            this.before = RenderScopeChecks.before();
            this.phase = phase != null ? phase : GbufferPrograms.getCurrentPhase();
            this.hasPhase = phase != null;
            this.hasSpecial = special != null;
            stateDepth = GLSMAttribStack.pushState(states);
            CapturedRenderingState.INSTANCE.pushEntityState();
            BlockMaterialAttribute.push();
            if (hasPhase) GbufferPrograms.pushOverridePhase(phase);
            if (hasSpecial) GbufferPrograms.setupSpecialRenderCondition(special);
            GbufferPrograms.setBlockEntityDefaults();
            BlockMaterialAttribute.setResolved(-1);
        }

        private void observed() {
            GbufferPrograms.onEntityRenderBoundary();
            RenderScopeChecks.observed(kind, phase);
        }

        @Override
        public void close() {
            try {
                if (hasSpecial) GbufferPrograms.teardownSpecialRenderCondition();
                if (hasPhase) GbufferPrograms.popOverridePhase();
                BlockMaterialAttribute.pop();
                CapturedRenderingState.INSTANCE.popEntityState();
            } finally {
                GLSMAttribStack.popStateTo(stateDepth);
                restoreProgram();
                RenderScopeChecks.restored(kind, before);
            }
        }
    }

    /** A TESR or entity may leave a mod program bound; close the boundary with Iris owning the next draw again. */
    private static void restoreProgram() {
        if (Iris.getPipelineManager().getPipelineNullable() instanceof DeferredWorldRenderingPipeline pipeline
            && pipeline.shouldOverrideShaders() && !GLStateManager.isForeignDraw()) {
            if (GLSMPrograms.getActiveProgram() != pipeline.getActivePassProgramId()) GLSMPrograms.glUseProgram(0);
            GbufferPrograms.onEntityRenderBoundary();
        }
    }

    private ObjectRenderScopes() {}
}
