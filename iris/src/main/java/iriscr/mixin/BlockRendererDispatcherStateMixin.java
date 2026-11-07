package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import iriscr.terrain.TerrainMeshHolder;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BlockRendererDispatcher;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.terrain.compile.ChunkBufferBuilder;

/** Material IDs use the actual state the dispatcher renders, e.g. snowy grass, not the stored state. */
@Mixin(BlockRendererDispatcher.class)
public abstract class BlockRendererDispatcherStateMixin {
    @WrapOperation(method = "renderBlock", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/block/state/IBlockState;getActualState(Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/state/IBlockState;"))
    private IBlockState iriscr$actualState(IBlockState state, IBlockAccess access, BlockPos pos, Operation<IBlockState> original,
                                           @Local(argsOnly = true) BufferBuilder buffer) {
        final IBlockState actual = original.call(state, access, pos);
        if (buffer instanceof ChunkBufferBuilder chunk) ((TerrainMeshHolder) chunk.getContext()).iriscr$mesh().actualState(actual, access, pos);
        return actual;
    }
}
