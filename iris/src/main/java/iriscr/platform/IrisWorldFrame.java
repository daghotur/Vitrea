package iriscr.platform;

import com.gtnewhorizons.angelica.compat.mojang.Camera;
import com.gtnewhorizons.angelica.glsm.GLSMBlend;
import com.gtnewhorizons.angelica.glsm.GLSMAttribStack;
import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import com.gtnewhorizons.angelica.client.rendering.TextureTracker;
import com.gtnewhorizons.angelica.glsm.StateSet;
import com.gtnewhorizons.angelica.glsm.GLSMCurrentAttribs;
import com.gtnewhorizons.angelica.glsm.GLSMDepthStencilAlpha;
import com.gtnewhorizons.angelica.mixins.interfaces.EntityRendererAccessor;
import com.gtnewhorizons.angelica.rendering.RenderingState;
import iriscr.checks.FrameChecks;
import iriscr.checks.ShadowPassChecks;
import net.coderbot.iris.pipeline.ShadowRenderer;
import net.coderbot.iris.pipeline.DeferredWorldRenderingPipeline;
import net.minecraft.client.renderer.culling.ICamera;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.render.viewport.ViewportProvider;
import net.coderbot.iris.Iris;
import net.coderbot.iris.gl.program.Program;
import net.coderbot.iris.pipeline.WorldRenderingPhase;
import net.coderbot.iris.pipeline.WorldRenderingPipeline;
import net.coderbot.iris.pipeline.HandRenderer;
import net.coderbot.iris.layer.GbufferPrograms;
import net.irisshaders.iris.api.v0.IrisApi;
import net.coderbot.iris.uniforms.CapturedRenderingState;
import net.coderbot.iris.uniforms.SystemTimeUniforms;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.BlockRenderLayer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;

/** The Iris world frame inside EntityRenderer.renderWorldPass: begin after culling setup, terrain phases, composite/final. */
public final class IrisWorldFrame {
    private static boolean deferredLitParticles, deferredParticles;
    public static void captureCamera(float partialTicks) {
        final Minecraft mc = Minecraft.getMinecraft();
        final Entity view = mc.getRenderViewEntity();
        if (view != null) {
            Camera.INSTANCE.update(view, partialTicks);
            RenderingState.INSTANCE.setCameraPosition(Camera.INSTANCE.getEntityPos().x, Camera.INSTANCE.getEntityPos().y, Camera.INSTANCE.getEntityPos().z);
        }
        RenderingState.INSTANCE.setFov(((EntityRendererAccessor) mc.entityRenderer).iriscr$getFov(partialTicks, true));
    }

    public static void begin(float partialTicks) {
        ParticleFrustumCulling.clearView();
        deferredLitParticles = deferredParticles = false;
        Iris.tryLoadShaderpackWhenPossible();
        CapturedRenderingState.INSTANCE.setTickDelta(partialTicks);
        SystemTimeUniforms.COUNTER.beginFrame();
        SystemTimeUniforms.TIMER.beginFrame(System.nanoTime());
        Program.unbind();
        final WorldRenderingPipeline pipeline = Iris.getPipelineManager().preparePipeline(Iris.getCurrentDimensionName());
        GLSMCurrentAttribs.setShaderColor(1f, 1f, 1f, 1f);
        pipeline.beginLevelRendering();
        FrameChecks.event("begin");
    }

    public static void shadows(net.minecraft.client.renderer.EntityRenderer renderer, ICamera camera, Entity viewEntity) {
        final WorldRenderingPipeline pipeline = Iris.getPipelineManager().getPipelineNullable();
        com.gtnewhorizons.angelica.glsm.hooks.GLSMHooks.resolvePendingProgram();
        pipeline.rebindCurrentPass();
        ShadowPassChecks.beforePass();
        final int previousReadFramebuffer = GLSMFramebuffer.getReadFramebuffer();
        final Viewport viewport = ((ViewportProvider) camera).sodium$createViewport();
        final Viewport previousViewport = ShadowRenderer.setPlayerViewport(viewport);
        final WorldRenderingPhase previous = pipeline.getPhase();
        RenderDevice.enterManagedCode();
        try {
            // Shadow entities and TESRs can change texture enables, masks, lighting and current values.
            // Restore them before matching the enclosing pass: texture-enable callbacks update its inputs.
            final int stateDepth = pipeline instanceof DeferredWorldRenderingPipeline
                ? GLSMAttribStack.pushState(StateSet.forMask(GL11.GL_ALL_ATTRIB_BITS)) : -1;
            try {
                pipeline.renderShadows(renderer, Camera.INSTANCE);
            } finally {
                try {
                    if (stateDepth >= 0) {
                        final int beforePopTexture = GLSMTextures.getBoundTextureForServerState(0);
                        GLSMAttribStack.popStateTo(stateDepth);
                        final int restoredTexture = GLSMTextures.getBoundTextureForServerState(0);
                        if (beforePopTexture != restoredTexture && Iris.enabled) {
                            // GLSM restores bindings directly during pop, so replay the unit-0 bind observers.
                            TextureTracker.INSTANCE.onBindTexture();
                            pipeline.onBindTexture(restoredTexture);
                        }
                    }
                } finally {
                    try {
                        pipeline.setPhase(previous);
                        pipeline.rebindCurrentPass();
                    } finally {
                        // Pass binding owns the draw target; preserve a distinct caller read target as well.
                        GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFramebuffer);
                    }
                }
            }
        } finally {
            try {
                RenderDevice.exitManagedCode();
            } finally {
                ShadowRenderer.setPlayerViewport(previousViewport);
                ShadowPassChecks.afterPass();
            }
        }
        if (Iris.enabled && RenderingState.INSTANCE.isRenderingWorld()
            && Iris.getIrisConfig().isParticleFrustumCullingEnabled() && pipeline.shouldUseFrustumCulling()) {
            ParticleFrustumCulling.setView(viewport, viewEntity);
        }
    }

    public static boolean deferParticles(boolean lit) {
        if (!IrisApi.getInstance().isShaderPackInUse() || Iris.getPipelineManager().getPipelineNullable().shouldRenderParticlesBeforeDeferred()) return false;
        if (lit) deferredLitParticles = true;
        else deferredParticles = true;
        return true;
    }

    public static void beforeLayer(BlockRenderLayer layer) {
        final WorldRenderingPipeline pipeline = Iris.getPipelineManager().getPipelineNullable();
        if (layer == BlockRenderLayer.TRANSLUCENT) {
            FrameChecks.opaqueTerrainDone();
            pipeline.beginHand();
            HandRenderer.INSTANCE.renderSolid(CapturedRenderingState.INSTANCE.getTickDelta(), Camera.INSTANCE,
                Minecraft.getMinecraft().renderGlobal, pipeline);
            pipeline.beginTranslucents();
            FrameChecks.event("translucents");
        }
        pipeline.setPhase(switch (layer) {
            case SOLID -> WorldRenderingPhase.TERRAIN_SOLID;
            case CUTOUT_MIPPED -> WorldRenderingPhase.TERRAIN_CUTOUT_MIPPED;
            case CUTOUT -> WorldRenderingPhase.TERRAIN_CUTOUT;
            case TRANSLUCENT -> WorldRenderingPhase.TERRAIN_TRANSLUCENT;
        });
        FrameChecks.event(layer.name());
    }

    public static void afterLayer() {
        Iris.getPipelineManager().getPipelineNullable().setPhase(WorldRenderingPhase.NONE);
    }

    public static void end() {
        final WorldRenderingPipeline pipeline = Iris.getPipelineManager().getPipelineNullable();
        final Minecraft mc = Minecraft.getMinecraft();
        final float ticks = CapturedRenderingState.INSTANCE.getTickDelta();
        if (deferredLitParticles || deferredParticles) {
            final int depth = GbufferPrograms.beginParticles();
            mc.entityRenderer.enableLightmap();
            try {
                if (deferredLitParticles) mc.effectRenderer.renderLitParticles(mc.getRenderViewEntity(), ticks);
                if (deferredParticles) {
                    ParticleFrustumCulling.draw(() -> mc.effectRenderer.renderParticles(mc.getRenderViewEntity(), ticks));
                }
            } finally {
                mc.entityRenderer.disableLightmap();
                GbufferPrograms.endParticles(depth);
                deferredLitParticles = deferredParticles = false;
            }
        }
        HandRenderer.INSTANCE.renderTranslucent(ticks, Camera.INSTANCE, mc.renderGlobal, pipeline);
        pipeline.finalizeLevelRendering();
        Program.unbind();
        GLSMDepthStencilAlpha.glDepthMask(true);
        GLSMBlend.disableBlend();
        GLSMDepthStencilAlpha.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        GLSMDepthStencilAlpha.enableAlphaTest();
        FrameChecks.finalDone();
    }

    private IrisWorldFrame() {}
}
