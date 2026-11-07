package iriscr.mixin;

import com.gtnewhorizons.angelica.rendering.celeritas.iris.BlockRenderContext;
import com.gtnewhorizons.angelica.rendering.celeritas.iris.ContextAwareChunkVertexEncoder;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import iriscr.terrain.TerrainEncoderContext;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildBuffers;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Every Iris encoder of a build's per-pass builders reads the build context's block data. */
@Mixin(value = ChunkBuildBuffers.class, remap = false)
public abstract class ChunkBuildBuffersContextMixin implements TerrainEncoderContext {
    @Unique private BlockRenderContext iriscr$blockContext;

    @Override
    public void iriscr$setBlockContext(BlockRenderContext context) {
        iriscr$blockContext = context;
    }

    @WrapOperation(method = "createBuilder", at = @At(value = "INVOKE",
        target = "Lorg/embeddedt/embeddium/impl/render/chunk/vertex/format/ChunkVertexType;createEncoder()Lorg/embeddedt/embeddium/impl/render/chunk/vertex/format/ChunkVertexEncoder;"))
    private ChunkVertexEncoder iriscr$contextEncoder(ChunkVertexType type, Operation<ChunkVertexEncoder> original) {
        final ChunkVertexEncoder encoder = original.call(type);
        if (encoder instanceof ContextAwareChunkVertexEncoder aware) {
            if (iriscr$blockContext == null) throw new IllegalStateException("Iris terrain encoder outside a forge122 chunk build context");
            aware.setContext(iriscr$blockContext);
        }
        return encoder;
    }
}
