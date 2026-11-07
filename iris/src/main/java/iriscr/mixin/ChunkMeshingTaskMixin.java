package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import iriscr.checks.TerrainWorldChecks;
import iriscr.terrain.TerrainMeshContext;
import iriscr.terrain.TerrainMeshHolder;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BlockRendererDispatcher;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildBuffers;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.terrain.compile.VintageChunkBuildContext;
import org.taumc.celeritas.impl.render.terrain.compile.task.ChunkBuilderMeshingTask;

/** Opens the Iris block data of every block render call of a section walk and applies shader-pack layers. */
@Mixin(value = ChunkBuilderMeshingTask.class, remap = false)
public abstract class ChunkMeshingTaskMixin {
    private static final String EXECUTE = "execute(Lorg/embeddedt/embeddium/impl/render/chunk/compile/ChunkBuildContext;Lorg/embeddedt/embeddium/impl/util/task/CancellationToken;)Lorg/embeddedt/embeddium/impl/render/chunk/compile/ChunkBuildOutput;";

    @WrapOperation(method = EXECUTE, at = @At(value = "INVOKE",
        target = "Lorg/taumc/celeritas/impl/render/terrain/compile/VintageChunkBuildContext;setupTranslation(III)V"))
    private void iriscr$section(VintageChunkBuildContext context, int x, int y, int z, Operation<Void> original) {
        original.call(context, x, y, z);
        ((TerrainMeshHolder) context).iriscr$mesh().beginSection(context.buffers);
    }

    @WrapOperation(method = EXECUTE, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/block/Block;canRenderInLayer(Lnet/minecraft/block/state/IBlockState;Lnet/minecraft/util/BlockRenderLayer;)Z"))
    private boolean iriscr$packLayer(Block block, IBlockState state, BlockRenderLayer layer, Operation<Boolean> original,
                                     @Local(argsOnly = true) ChunkBuildContext context) {
        final BlockRenderLayer forced = ((TerrainMeshHolder) context).iriscr$mesh().layerOverride(block);
        return forced != null ? forced == layer : original.call(block, state, layer);
    }

    @WrapOperation(method = EXECUTE, at = @At(value = "INVOKE", remap = true,
        target = "Lnet/minecraft/client/renderer/BlockRendererDispatcher;renderBlock(Lnet/minecraft/block/state/IBlockState;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/client/renderer/BufferBuilder;)Z"))
    private boolean iriscr$blockData(BlockRendererDispatcher dispatcher, IBlockState state, BlockPos pos, IBlockAccess access, BufferBuilder buffer,
                                     Operation<Boolean> original, @Local(argsOnly = true) ChunkBuildContext context) {
        final TerrainMeshContext mesh = ((TerrainMeshHolder) context).iriscr$mesh();
        if (!mesh.isActive()) return original.call(dispatcher, state, pos, access, buffer);
        mesh.beginBlock(state, pos, access, buffer);
        try {
            return original.call(dispatcher, state, pos, access, buffer);
        } finally {
            mesh.endBlock();
        }
    }

    @WrapOperation(method = EXECUTE, at = @At(value = "INVOKE",
        target = "Lorg/taumc/celeritas/impl/render/terrain/compile/VintageChunkBuildContext;convertVanillaDataToCeleritasData(Lorg/embeddedt/embeddium/impl/render/chunk/compile/ChunkBuildBuffers;)V"))
    private void iriscr$checkMeshes(VintageChunkBuildContext context, ChunkBuildBuffers buffers, Operation<Void> original) {
        original.call(context, buffers);
        if (TerrainWorldChecks.ENABLED) TerrainWorldChecks.verifySection(context, buffers);
    }
}
