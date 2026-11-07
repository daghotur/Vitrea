package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import iriscr.platform.ObjectRenderScopes;
import net.coderbot.iris.gbuffer_overrides.matching.SpecialCondition;
import net.coderbot.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.entity.layers.LayerEnderDragonEyes;
import net.minecraft.client.renderer.entity.layers.LayerEndermanEyes;
import net.minecraft.client.renderer.entity.layers.LayerRenderer;
import net.minecraft.client.renderer.entity.layers.LayerSpiderEyes;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shader entityColor replaces the native fixed-function brightness combiner and its texture-unit 2 binding. */
@Mixin(RenderLivingBase.class)
public abstract class LivingEntityRenderScopeMixin {
    @Shadow protected abstract int getColorMultiplier(EntityLivingBase entity, float brightness, float partialTicks);

    @Inject(method = "setBrightness", at = @At("HEAD"), cancellable = true)
    private void iriscr$entityColour(EntityLivingBase entity, float partialTicks, boolean combineTextures,
                                     CallbackInfoReturnable<Boolean> cir) {
        if (!ObjectRenderScopes.active()) return;
        final int colour = getColorMultiplier(entity, entity.getBrightness(), partialTicks);
        final boolean customColour = (colour >>> 24) != 0;
        final boolean hurt = entity.hurtTime > 0 || entity.deathTime > 0;
        if ((!customColour && !hurt) || (!customColour && !combineTextures)) {
            CapturedRenderingState.INSTANCE.setCurrentEntityColor(0, 0, 0, 0);
            cir.setReturnValue(false);
        } else {
            if (hurt) CapturedRenderingState.INSTANCE.setCurrentEntityColor(1, 0, 0, 0.3f);
            else CapturedRenderingState.INSTANCE.setCurrentEntityColor((colour >> 16 & 255) / 255f,
                (colour >> 8 & 255) / 255f, (colour & 255) / 255f, 1 - (colour >>> 24) / 255f);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "unsetBrightness", at = @At("HEAD"), cancellable = true)
    private void iriscr$clearEntityColour(CallbackInfo ci) {
        if (!ObjectRenderScopes.active()) return;
        CapturedRenderingState.INSTANCE.setCurrentEntityColor(0, 0, 0, 0);
        ci.cancel();
    }

    @WrapOperation(method = "renderLayers", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/entity/layers/LayerRenderer;doRenderLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFF)V"))
    private void iriscr$eyeLayer(LayerRenderer<?> layer, EntityLivingBase entity, float swing, float swingAmount,
                                 float partialTicks, float age, float yaw, float pitch, float scale, Operation<Void> original) {
        if (!ObjectRenderScopes.active() || !(layer instanceof LayerSpiderEyes || layer instanceof LayerEndermanEyes || layer instanceof LayerEnderDragonEyes)) {
            original.call(layer, entity, swing, swingAmount, partialTicks, age, yaw, pitch, scale);
            return;
        }
        try (ObjectRenderScopes.Scope ignored = ObjectRenderScopes.special(SpecialCondition.ENTITY_EYES)) {
            original.call(layer, entity, swing, swingAmount, partialTicks, age, yaw, pitch, scale);
        }
    }
}
