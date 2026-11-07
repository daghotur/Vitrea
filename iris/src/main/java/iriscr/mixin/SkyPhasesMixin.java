package iriscr.mixin;

import com.gtnewhorizons.angelica.glsm.GLSMMatrices;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import iriscr.platform.WorldPasses;
import net.coderbot.iris.Iris;
import net.coderbot.iris.pipeline.WorldRenderingPhase;
import net.coderbot.iris.pipeline.WorldRenderingPipeline;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Native sky sub-stages and shader-pack visibility switches, including both VBO and display-list skies. */
@Mixin(RenderGlobal.class)
public abstract class SkyPhasesMixin {
    private static WorldRenderingPipeline iriscr$pipeline() {
        return Iris.getPipelineManager().getPipelineNullable();
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/WorldClient;getSkyColor(Lnet/minecraft/entity/Entity;F)Lnet/minecraft/util/math/Vec3d;"))
    private void iriscr$sky(float ticks, int pass, CallbackInfo ci) {
        iriscr$pipeline().setPhase(WorldRenderingPhase.SKY);
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/WorldProvider;calcSunriseSunsetColors(FF)[F"))
    private void iriscr$sunset(float ticks, int pass, CallbackInfo ci) {
        iriscr$pipeline().setPhase(WorldRenderingPhase.SUNSET);
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/RenderGlobal;SUN_TEXTURES:Lnet/minecraft/util/ResourceLocation;"))
    private void iriscr$sun(float ticks, int pass, CallbackInfo ci) {
        iriscr$pipeline().setPhase(WorldRenderingPhase.SUN);
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/RenderGlobal;MOON_PHASES_TEXTURES:Lnet/minecraft/util/ResourceLocation;"))
    private void iriscr$moon(float ticks, int pass, CallbackInfo ci) {
        iriscr$pipeline().setPhase(WorldRenderingPhase.MOON);
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/WorldClient;getStarBrightness(F)F"))
    private void iriscr$stars(float ticks, int pass, CallbackInfo ci) {
        iriscr$pipeline().setPhase(WorldRenderingPhase.STARS);
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/WorldClient;getHorizon()D"))
    private void iriscr$void(float ticks, int pass, CallbackInfo ci) {
        iriscr$pipeline().setPhase(WorldRenderingPhase.VOID);
    }

    @Inject(method = "renderSky(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/WorldClient;getCelestialAngle(F)F"),
        slice = @Slice(from = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/WorldClient;getRainStrength(F)F"),
            to = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/RenderGlobal;SUN_TEXTURES:Lnet/minecraft/util/ResourceLocation;")))
    private void iriscr$tiltSun(float ticks, int pass, CallbackInfo ci) {
        GLSMMatrices.glRotatef(iriscr$pipeline().getSunPathRotation(), 0, 0, 1);
    }

    @ModifyExpressionValue(method = "renderSky(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/WorldClient;getStarBrightness(F)F"))
    private float iriscr$starVisibility(float brightness) {
        return iriscr$pipeline().shouldRenderStars() ? brightness : 0;
    }

    @WrapOperation(method = "renderSky(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;draw()V"))
    private void iriscr$celestialVisibility(Tessellator tessellator, Operation<Void> original) {
        final WorldRenderingPipeline pipeline = iriscr$pipeline();
        final WorldRenderingPhase phase = pipeline.getPhase();
        if ((phase == WorldRenderingPhase.SUN && !pipeline.shouldRenderSun()) || (phase == WorldRenderingPhase.MOON && !pipeline.shouldRenderMoon())) {
            tessellator.getBuffer().finishDrawing();
            tessellator.getBuffer().reset();
        } else original.call(tessellator);
    }

    @WrapOperation(method = "renderSky(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/vertex/VertexBuffer;drawArrays(I)V"))
    private void iriscr$skyDiscVbo(VertexBuffer buffer, int mode, Operation<Void> original) {
        if (iriscr$pipeline().getPhase() != WorldRenderingPhase.SKY || iriscr$pipeline().shouldRenderSkyDisc()) original.call(buffer, mode);
    }

    @WrapOperation(method = "renderSky(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;callList(I)V"))
    private void iriscr$skyDiscList(int list, Operation<Void> original) {
        if (iriscr$pipeline().getPhase() != WorldRenderingPhase.SKY || iriscr$pipeline().shouldRenderSkyDisc()) original.call(list);
    }

    @ModifyExpressionValue(method = "renderClouds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/settings/GameSettings;shouldRenderClouds()I"))
    private int iriscr$cloudQuality(int vanilla) {
        return WorldPasses.cloudQuality(vanilla);
    }
}
