package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import iriscr.terrain.TerrainEncoderContext;
import iriscr.terrain.TerrainMeshContext;
import iriscr.terrain.TerrainMeshHolder;
import java.nio.ByteBuffer;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildBuffers;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildContext;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.terrain.compile.VintageChunkBuildContext;

/** Owns the build's Iris block data and replays it per quad while the BufferBuilder fallback is converted. */
@Mixin(value = VintageChunkBuildContext.class, remap = false)
public abstract class VintageChunkBuildContextMixin implements TerrainMeshHolder {
    /** DefaultVertexFormats.BLOCK quad: four 28-byte vertices */
    @Unique private static final int BLOCK_QUAD_BYTES = 28 * 4;
    @Unique private final TerrainMeshContext iriscr$mesh = new TerrainMeshContext();

    @Override
    public TerrainMeshContext iriscr$mesh() {
        return iriscr$mesh;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void iriscr$encoderContext(WorldClient world, RenderPassConfiguration<?> configuration, CallbackInfo ci) {
        ((TerrainEncoderContext) (Object) ((ChunkBuildContext) (Object) this).buffers).iriscr$setBlockContext(iriscr$mesh.block);
    }

    @Inject(method = "cleanup", at = @At("HEAD"))
    private void iriscr$reset(CallbackInfo ci) {
        iriscr$mesh.reset();
    }

    @WrapOperation(method = "convertVanillaDataToCeleritasData", at = @At(value = "INVOKE",
        target = "Lorg/taumc/celeritas/impl/render/terrain/compile/VintageChunkBuildContext;copyBlockData(Ljava/nio/ByteBuffer;Lorg/embeddedt/embeddium/impl/render/chunk/compile/ChunkBuildBuffers;Lorg/embeddedt/embeddium/impl/render/chunk/terrain/material/Material;)V"))
    private void iriscr$replayLayer(VintageChunkBuildContext self, ByteBuffer source, ChunkBuildBuffers buffers, Material material,
                                    Operation<Void> original, @Local(ordinal = 0) int layer) {
        iriscr$mesh.beginConversion(layer, source.limit() / BLOCK_QUAD_BYTES);
        try {
            original.call(self, source, buffers, material);
        } finally {
            iriscr$mesh.endConversion();
        }
    }

    // Called once per converted quad, before it is pushed
    @WrapOperation(method = "copyBlockData", at = @At(value = "INVOKE",
        target = "Lorg/taumc/celeritas/impl/render/terrain/compile/VintageChunkBuildContext;selectMaterial(Lorg/embeddedt/embeddium/impl/render/chunk/terrain/material/Material;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;)Lorg/embeddedt/embeddium/impl/render/chunk/terrain/material/Material;"))
    private Material iriscr$quadContext(VintageChunkBuildContext self, Material material, TextureAtlasSprite sprite, Operation<Material> original) {
        return iriscr$mesh.nextQuad() ? material : original.call(self, material, sprite);
    }
}
