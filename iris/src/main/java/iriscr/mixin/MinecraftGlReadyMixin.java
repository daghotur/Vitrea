package iriscr.mixin;

import iriscr.platform.IrisBootstrap;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftGlReadyMixin {
    @Inject(method = "init", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/OpenGlHelper;initializeTextures()V", shift = At.Shift.AFTER))
    private void iriscr$glReady(CallbackInfo ci) { IrisBootstrap.afterGl(); }
}
