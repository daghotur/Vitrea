package iriscr.mixin;

import com.gtnewhorizons.angelica.rendering.RenderingState;
import java.nio.FloatBuffer;
import net.minecraft.client.renderer.ActiveRenderInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Iris uniforms read the camera matrices that ActiveRenderInfo captures after setupCameraTransform. */
@Mixin(ActiveRenderInfo.class)
public abstract class RenderStateCaptureMixin {
    @Shadow @Final private static FloatBuffer MODELVIEW;
    @Shadow @Final private static FloatBuffer PROJECTION;

    @Inject(method = "updateRenderInfo(Lnet/minecraft/entity/Entity;Z)V", at = @At("TAIL"), remap = false)
    private static void iriscr$captureMatrices(CallbackInfo ci) {
        RenderingState.INSTANCE.setProjectionMatrix(PROJECTION);
        RenderingState.INSTANCE.setModelViewMatrix(MODELVIEW);
    }
}
