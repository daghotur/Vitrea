package iriscr.mixin;

import net.coderbot.iris.Iris;
import net.coderbot.iris.config.IrisConfig;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleManager.class)
public abstract class BlockBreakingParticlesMixin {
    // Forge's custom destroy-effects hook runs before this vanilla particle branch.
    @Inject(method = "addBlockDestroyEffects", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/block/state/IBlockState;getActualState(Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/state/IBlockState;"),
        cancellable = true)
    private void iriscr$skipVanillaBreakParticles(BlockPos pos, IBlockState state, CallbackInfo ci) {
        IrisConfig config = Iris.getIrisConfig();
        if (config != null && !config.shouldRenderBlockBreakingParticles()) {
            ci.cancel();
        }
    }
}
