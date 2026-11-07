package iriscr.mixin;

import net.coderbot.iris.shadows.ShadowRenderingState;
import net.minecraft.entity.Entity;
import net.minecraft.tileentity.TileEntity;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {Entity.class, TileEntity.class}, priority = 1100)
public abstract class EntityCullingShadowMixin {
    @Dynamic("Added by the optional EntityCulling mod")
    @Inject(method = "isCulled()Z", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 0)
    private void iriscr$keepShadowCasters(CallbackInfoReturnable<Boolean> ci) {
        if (ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
            ci.setReturnValue(false);
        }
    }
}
