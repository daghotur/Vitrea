package iriscr.vertices;

/** Iris side data saved alongside BufferBuilder.State's ordinary vertex bytes. */
public interface NativeBufferState {
    NativeVertexData.Snapshot iriscr$getVertexData();
    void iriscr$setVertexData(NativeVertexData.Snapshot snapshot);
}
