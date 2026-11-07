package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import iriscr.vertices.NativeBufferAttributes;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Extends actual native uploader draws while preserving Minecraft's ordinary preDraw/postDraw callbacks. */
@Mixin(WorldVertexBufferUploader.class)
public abstract class WorldVertexBufferUploaderMixin {
    @WrapOperation(method = "draw", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;glDrawArrays(III)V"))
    private void iriscr$nativeAttributes(int mode, int first, int count, Operation<Void> original, @Local(argsOnly = true) BufferBuilder builder) {
        final boolean bound = NativeBufferAttributes.begin(builder);
        try {
            original.call(mode, first, count);
        } finally {
            if (bound) NativeBufferAttributes.end();
        }
    }
}
