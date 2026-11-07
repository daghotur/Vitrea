package iriscr.mixin;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnewhorizons.angelica.rendering.StateAwareTessellator;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import iriscr.vertices.NativeBufferContext;
import iriscr.vertices.NativeBufferState;
import iriscr.vertices.NativeVertexData;
import java.nio.ByteBuffer;
import java.util.Comparator;
import net.minecraft.client.renderer.BufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds write-time attribution and the real StateAwareTessellator contract to native BufferBuilder. */
@Mixin(BufferBuilder.class)
public abstract class BufferBuilderStateMixin implements NativeBufferContext, StateAwareTessellator {
    @Shadow private int vertexCount;
    @Unique private final NativeVertexData iriscr$data = new NativeVertexData();

    @Override public NativeVertexData iriscr$vertexData() { return iriscr$data; }

    @Inject(method = {"endVertex", "addVertexData"}, at = @At("RETURN"))
    private void iriscr$capture(CallbackInfo ci) {
        if (GLStateManager.isMainThread()) iriscr$data.capture(vertexCount);
        else if (iriscr$data.celeritasMeshing) iriscr$data.captureMeshing(vertexCount);
    }

    @Inject(method = "putBulkData", at = @At("RETURN"), remap = false)
    private void iriscr$captureBulk(ByteBuffer buffer, CallbackInfo ci) {
        if (GLStateManager.isMainThread()) iriscr$data.capture(vertexCount);
        else if (iriscr$data.celeritasMeshing) iriscr$data.captureMeshing(vertexCount);
    }

    @Inject(method = "reset", at = @At("RETURN"))
    private void iriscr$reset(CallbackInfo ci) { iriscr$data.reset(); }

    @Inject(method = "getVertexState", at = @At("RETURN"))
    private void iriscr$save(CallbackInfoReturnable<BufferBuilder.State> cir) {
        ((NativeBufferState) cir.getReturnValue()).iriscr$setVertexData(iriscr$data.snapshot());
    }

    @Inject(method = "setVertexState", at = @At("RETURN"))
    private void iriscr$restore(BufferBuilder.State state, CallbackInfo ci) {
        iriscr$data.restore(((NativeBufferState) state).iriscr$getVertexData());
    }

    @WrapOperation(method = "sortVertexData", at = @At(value = "INVOKE", target = "Ljava/util/Arrays;sort([Ljava/lang/Object;Ljava/util/Comparator;)V"))
    private void iriscr$sort(Object[] order, Comparator<?> comparator, Operation<Void> original) {
        original.call(order, comparator);
        iriscr$data.sort(order);
    }

    @Override public void angelica$setAppliedAo(boolean flag) { iriscr$data.setAppliedAo(flag); }
    @Override public void angelica$setNoDirectionalShading(boolean flag) { iriscr$data.setNoDirectionalShading(flag); }
    @Override public void angelica$setCeleritasMeshing(boolean active) { iriscr$data.celeritasMeshing = active; }
    @Override public boolean angelica$isCeleritasMeshing() { return iriscr$data.celeritasMeshing; }
    @Override public int[] angelica$getVertexStates() { return iriscr$data.states(); }
    @Override public int[] angelica$getShaderOverrideBlockIds() { return iriscr$data.overrides(); }
    @Override public void angelica$setShaderOverrideBlockId(short blockId) { iriscr$data.setOverride(blockId); }
    @Override public short angelica$getShaderOverrideBlockId() { return iriscr$data.override(); }
}
