package glsmspike.mixin.cr;

import glsmspike.KhrDebugLog;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ставит KhrDebugLog сразу после Display.create, как раньше CoreContextMixin (SPIKE-CLEANROOM.md §3.1, В6).
 * Контекст создаёт сам Cleanroom в Minecraft#init, Display.create его только сверяет — поэтому здесь не @Redirect. */
@Mixin(value = Minecraft.class, priority = 100)
public class CrDisplayHookMixin {

    @Inject(
            method = "createDisplay",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/opengl/Display;create(Lorg/lwjgl/opengl/PixelFormat;)V",
                    shift = At.Shift.AFTER))
    private void glsmspike$registerKhrDebugLog(CallbackInfo ci) {
        KhrDebugLog.register();
    }
}
