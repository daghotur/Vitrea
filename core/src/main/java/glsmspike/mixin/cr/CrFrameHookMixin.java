package glsmspike.mixin.cr;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnewhorizons.angelica.glsm.hooks.FrameHooks;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Service GLSM's texture lifetime at Cleanroom's client frame boundaries. */
@Mixin(Minecraft.class)
public abstract class CrFrameHookMixin {
    @Unique private boolean glsmspike$frameHooksStarted;

    @Shadow public abstract boolean isCallingFromMinecraftThread();

    @Inject(method = "runGameLoop", at = @At("HEAD"), require = 1)
    private void glsmspike$beginFirstFrame(CallbackInfo ci) {
        if (glsmspike$frameHooksStarted) return;
        // The client loop runs after Forge startup, including when no splash thread was created.
        GLStateManager.markSplashComplete("Cleanroom runGameLoop");
        FrameHooks.bootstrapFirstFrame();
        glsmspike$frameHooksStarted = true;
    }

    @Inject(method = "updateDisplay", at = @At("HEAD"), require = 1)
    private void glsmspike$endFrame(CallbackInfo ci) {
        if (glsmspike$frameHooksStarted && isCallingFromMinecraftThread()) FrameHooks.frameEnd();
    }

    @Inject(method = "updateDisplay", at = @At("RETURN"), require = 1)
    private void glsmspike$beginFrame(CallbackInfo ci) {
        if (glsmspike$frameHooksStarted && isCallingFromMinecraftThread()) FrameHooks.frameBegin();
    }
}
