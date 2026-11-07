package iriscr.mixin;

import iriscr.vertices.NativeBufferState;
import iriscr.vertices.NativeVertexData;
import net.minecraft.client.renderer.BufferBuilder;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Keeps cached BufferBuilder bytes and their object/material attribution in the same lifetime. */
@Mixin(BufferBuilder.State.class)
public abstract class BufferBuilderSavedStateMixin implements NativeBufferState {
    @Unique @Nullable private NativeVertexData.Snapshot iriscr$data;
    @Override public NativeVertexData.Snapshot iriscr$getVertexData() { return iriscr$data; }
    @Override public void iriscr$setVertexData(NativeVertexData.Snapshot snapshot) { iriscr$data = snapshot; }
}
