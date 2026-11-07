package iriscr.mixin;

import net.coderbot.iris.Iris;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.RenderGlobal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The pipeline of a new world exists before its sections are built, so they start in the right layout. */
@Mixin(RenderGlobal.class)
public abstract class WorldLoadPipelineMixin {
    @Inject(method = "setWorldAndLoadRenderers", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderGlobal;loadRenderers()V"))
    private void iriscr$preparePipeline(WorldClient world, CallbackInfo ci) {
        Iris.getPipelineManager().preparePipeline(Iris.getCurrentDimensionName());
    }

    @Inject(method = "setWorldAndLoadRenderers", at = @At("TAIL"))
    private void iriscr$releasePipeline(WorldClient world, CallbackInfo ci) {
        if (world == null && Iris.getPipelineManager().getPipelineNullable() != null) {
            Iris.getPipelineManager().destroyPipeline();
        }
    }
}
