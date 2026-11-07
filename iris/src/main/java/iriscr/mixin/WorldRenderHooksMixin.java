package iriscr.mixin;

import com.gtnewhorizons.angelica.rendering.RenderingState;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import iriscr.platform.IrisWorldFrame;
import iriscr.platform.ParticleFrustumCulling;
import iriscr.platform.WorldPasses;
import net.coderbot.iris.Iris;
import net.coderbot.iris.layer.GbufferPrograms;
import net.coderbot.iris.pipeline.WorldRenderingPhase;
import net.coderbot.iris.shaderpack.CloudSetting;
import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockRenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Native world boundaries and scoped non-terrain passes; all exits restore their enclosing phase. */
@Mixin(EntityRenderer.class)
public abstract class WorldRenderHooksMixin {
    @WrapMethod(method = "renderWorld")
    private void iriscr$worldScope(float partialTicks, long finishTimeNano, Operation<Void> original) {
        ParticleFrustumCulling.beginFrame();
        RenderingState.INSTANCE.setRenderingWorld(true);
        try {
            original.call(partialTicks, finishTimeNano);
        } finally {
            ParticleFrustumCulling.clearView();
            RenderingState.INSTANCE.setRenderingWorld(false);
        }
    }

    // Forge's Entity overload keeps its MCP name at runtime
    @Inject(method = "renderWorldPass", at = @At(value = "INVOKE", shift = At.Shift.AFTER, remap = false,
        target = "Lnet/minecraft/client/renderer/ActiveRenderInfo;updateRenderInfo(Lnet/minecraft/entity/Entity;Z)V"))
    private void iriscr$camera(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        IrisWorldFrame.captureCamera(partialTicks);
    }

    @Inject(method = "renderWorldPass", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/client/renderer/culling/ClippingHelperImpl;getInstance()Lnet/minecraft/client/renderer/culling/ClippingHelper;"))
    private void iriscr$beginWorld(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        IrisWorldFrame.begin(partialTicks);
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/RenderGlobal;setupTerrain(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/renderer/culling/ICamera;IZ)V"))
    private void iriscr$shadows(RenderGlobal global, Entity entity, double ticks, ICamera camera, int frame, boolean spectator, Operation<Void> original) {
        IrisWorldFrame.shadows((EntityRenderer) (Object) this, camera, entity);
        original.call(global, entity, ticks, camera, frame, spectator);
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderGlobal;renderSky(FI)V"))
    private void iriscr$sky(RenderGlobal global, float ticks, int pass, Operation<Void> original) {
        final WorldRenderingPhase previous = WorldPasses.begin(WorldRenderingPhase.CUSTOM_SKY);
        try { original.call(global, ticks, pass); } finally { WorldPasses.end(previous); }
    }

    @ModifyExpressionValue(method = "renderWorldPass", at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;renderDistanceChunks:I"))
    private int iriscr$skyAtAnyDistance(int distance) {
        return IrisApi.getInstance().isShaderPackInUse() ? Math.max(4, distance) : distance;
    }

    @ModifyConstant(method = "renderWorldPass", constant = @Constant(doubleValue = 128.0D), require = 2)
    private double iriscr$cloudsAfterTranslucents(double height) {
        return IrisApi.getInstance().isShaderPackInUse() ? Double.NEGATIVE_INFINITY : height;
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/EntityRenderer;renderCloudsCheck(Lnet/minecraft/client/renderer/RenderGlobal;FIDDD)V"))
    private void iriscr$clouds(EntityRenderer renderer, RenderGlobal global, float ticks, int pass, double x, double y, double z, Operation<Void> original) {
        if (Iris.getPipelineManager().getPipelineNullable().getCloudSetting() == CloudSetting.OFF) return;
        final WorldRenderingPhase previous = WorldPasses.begin(WorldRenderingPhase.CLOUDS);
        try { original.call(renderer, global, ticks, pass, x, y, z); } finally { WorldPasses.end(previous); }
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/RenderGlobal;renderEntities(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/renderer/culling/ICamera;F)V"))
    private void iriscr$entities(RenderGlobal global, Entity entity, ICamera camera, float ticks, Operation<Void> original) {
        GbufferPrograms.beginEntityLoop();
        try { original.call(global, entity, camera, ticks); } finally { GbufferPrograms.endEntityLoop(); }
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;renderRainSnow(F)V"))
    private void iriscr$weather(EntityRenderer renderer, float ticks, Operation<Void> original) {
        final var pipeline = Iris.getPipelineManager().getPipelineNullable();
        if (!pipeline.shouldRenderWeather()) return;
        final WorldRenderingPhase previous = WorldPasses.begin(WorldRenderingPhase.RAIN_SNOW);
        if (pipeline.shouldWriteRainAndSnowToDepthBuffer()) com.gtnewhorizons.angelica.glsm.GLSMDepthStencilAlpha.glDepthMask(true);
        try { original.call(renderer, ticks); } finally { WorldPasses.end(previous); }
    }

    @WrapOperation(method = "updateRenderer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;addRainParticles()V"))
    private void iriscr$rainParticles(EntityRenderer renderer, Operation<Void> original) {
        final var pipeline = Iris.getPipelineManager().getPipelineNullable();
        if (pipeline == null || pipeline.shouldRenderWeatherParticles()) original.call(renderer);
    }

    @ModifyExpressionValue(method = "renderCloudsCheck", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/settings/GameSettings;shouldRenderClouds()I"))
    private int iriscr$cloudQuality(int vanilla) {
        return WorldPasses.cloudQuality(vanilla);
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/ParticleManager;renderLitParticles(Lnet/minecraft/entity/Entity;F)V"))
    private void iriscr$litParticles(ParticleManager manager, Entity entity, float ticks, Operation<Void> original) {
        if (IrisWorldFrame.deferParticles(true)) return;
        final int depth = GbufferPrograms.beginParticles();
        try { original.call(manager, entity, ticks); } finally { GbufferPrograms.endParticles(depth); }
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/ParticleManager;renderParticles(Lnet/minecraft/entity/Entity;F)V"))
    private void iriscr$particles(ParticleManager manager, Entity entity, float ticks, Operation<Void> original) {
        if (IrisWorldFrame.deferParticles(false)) return;
        final int depth = GbufferPrograms.beginParticles();
        try { ParticleFrustumCulling.draw(() -> original.call(manager, entity, ticks)); }
        finally { GbufferPrograms.endParticles(depth); }
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/RenderGlobal;drawBlockDamageTexture(Lnet/minecraft/client/renderer/Tessellator;Lnet/minecraft/client/renderer/BufferBuilder;Lnet/minecraft/entity/Entity;F)V"))
    private void iriscr$damage(RenderGlobal global, Tessellator tessellator, BufferBuilder buffer, Entity entity, float ticks, Operation<Void> original) {
        final WorldRenderingPhase previous = WorldPasses.begin(WorldRenderingPhase.DESTROY);
        try { original.call(global, tessellator, buffer, entity, ticks); } finally { WorldPasses.end(previous); }
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderGlobal;renderWorldBorder(Lnet/minecraft/entity/Entity;F)V"))
    private void iriscr$border(RenderGlobal global, Entity entity, float ticks, Operation<Void> original) {
        final WorldRenderingPhase previous = WorldPasses.begin(WorldRenderingPhase.WORLD_BORDER);
        try { original.call(global, entity, ticks); } finally { WorldPasses.end(previous); }
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderGlobal;drawSelectionBox(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/util/math/RayTraceResult;IF)V"))
    private void iriscr$outline(RenderGlobal global, EntityPlayer player, RayTraceResult ray, int execute, float ticks, Operation<Void> original) {
        final WorldRenderingPhase previous = WorldPasses.begin(WorldRenderingPhase.OUTLINE);
        try { original.call(global, player, ray, execute, ticks); } finally { WorldPasses.end(previous); }
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/debug/DebugRenderer;renderDebug(FJ)V"))
    private void iriscr$debug(DebugRenderer renderer, float ticks, long nanos, Operation<Void> original) {
        final WorldRenderingPhase previous = WorldPasses.begin(WorldRenderingPhase.DEBUG);
        try { original.call(renderer, ticks, nanos); } finally { WorldPasses.end(previous); }
    }

    @WrapOperation(method = "renderHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemRenderer;renderItemInFirstPerson(F)V"))
    private void iriscr$vanillaHand(ItemRenderer renderer, float ticks, Operation<Void> original) {
        if (!IrisApi.getInstance().isShaderPackInUse()) original.call(renderer, ticks);
    }

    @WrapOperation(method = "renderHand", at = @At(value = "INVOKE", remap = false,
        target = "Lnet/minecraftforge/client/ForgeHooksClient;renderFirstPersonHand(Lnet/minecraft/client/renderer/RenderGlobal;FI)Z"))
    private boolean iriscr$vanillaHandEvent(RenderGlobal global, float ticks, int pass, Operation<Boolean> original) {
        return IrisApi.getInstance().isShaderPackInUse() || original.call(global, ticks, pass);
    }

    @WrapOperation(method = "renderWorldPass", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/RenderGlobal;renderBlockLayer(Lnet/minecraft/util/BlockRenderLayer;DILnet/minecraft/entity/Entity;)I"))
    private int iriscr$terrainPhase(RenderGlobal renderGlobal, BlockRenderLayer layer, double partialTicks, int pass, Entity entity, Operation<Integer> original) {
        IrisWorldFrame.beforeLayer(layer);
        try {
            return original.call(renderGlobal, layer, partialTicks, pass, entity);
        } finally {
            IrisWorldFrame.afterLayer();
        }
    }

    @Inject(method = "renderWorldPass", at = @At(value = "INVOKE", remap = false,
        target = "Lnet/minecraftforge/client/ForgeHooksClient;dispatchRenderLast(Lnet/minecraft/client/renderer/RenderGlobal;F)V"))
    private void iriscr$finalizeWorld(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        IrisWorldFrame.end();
    }
}
