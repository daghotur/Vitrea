package net.coderbot.iris.pipeline;

import com.gtnewhorizons.angelica.compat.mojang.Camera;
import com.gtnewhorizons.angelica.compat.mojang.GameModeUtil;
import com.gtnewhorizons.angelica.compat.mojang.InteractionHand;
import com.gtnewhorizons.angelica.event.RenderHandEvent;
import com.gtnewhorizons.angelica.glsm.GLSMAttribStack;
import com.gtnewhorizons.angelica.glsm.GLSMBlend;
import com.gtnewhorizons.angelica.glsm.GLSMDepthStencilAlpha;
import com.gtnewhorizons.angelica.glsm.GLSMMatrices;
import com.gtnewhorizons.angelica.glsm.StateSet;
import com.gtnewhorizons.angelica.mixins.interfaces.ItemRendererAccessor;
import com.gtnewhorizons.angelica.mixins.interfaces.EntityRendererAccessor;
import com.gtnewhorizons.angelica.rendering.RenderingState;
import com.gtnewhorizons.angelica.rendering.celeritas.BlockRenderLayer;
import lombok.Getter;
import net.coderbot.iris.block_rendering.BlockRenderingSettings;
import net.coderbot.iris.layer.GbufferPrograms;
import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.Project;

import java.util.Map;



public class HandRenderer {
    public static final HandRenderer INSTANCE = new HandRenderer();

    private boolean ACTIVE;
    private @Getter boolean renderingSolid;
    private @Getter boolean forgeHandCancelled;
    public static final float DEPTH = 0.125F;

    private void setupGlState(RenderGlobal gameRenderer, Camera camera, float tickDelta) {
        final Minecraft mc = Minecraft.getMinecraft();

        GLSMMatrices.glMatrixMode(GL11.GL_PROJECTION);
        GLSMMatrices.glLoadIdentity();
        // We need to scale the matrix by 0.125 so the hand doesn't clip through blocks.
        GLSMMatrices.glScalef(1.0F, 1.0F, DEPTH);

        if (mc.gameSettings.anaglyph) {
            GLSMMatrices.glTranslatef(-(EntityRenderer.anaglyphField * 2 - 1) * 0.07F, 0.0F, 0.0F);
        }

        if (((EntityRendererAccessor) mc.entityRenderer).iriscr$getCameraZoom() != 1.0D) {
            GLSMMatrices.glTranslatef((float) ((EntityRendererAccessor) mc.entityRenderer).iriscr$getCameraYaw(), (float) (-((EntityRendererAccessor) mc.entityRenderer).iriscr$getCameraPitch()), 0.0F);
            GLSMMatrices.glScaled(((EntityRendererAccessor) mc.entityRenderer).iriscr$getCameraZoom(), ((EntityRendererAccessor) mc.entityRenderer).iriscr$getCameraZoom(), 1.0D);
        }

        Project.gluPerspective(((EntityRendererAccessor) mc.entityRenderer).iriscr$getFov(tickDelta, false), (float) mc.displayWidth / (float) mc.displayHeight, 0.05F, ((EntityRendererAccessor) mc.entityRenderer).iriscr$getFarPlaneDistance() * 2.0F);

        GLSMMatrices.glMatrixMode(GL11.GL_MODELVIEW);
        GLSMMatrices.glLoadIdentity();

        if (mc.gameSettings.anaglyph) {
            GLSMMatrices.glTranslatef((EntityRenderer.anaglyphField * 2 - 1) * 0.1F, 0.0F, 0.0F);
        }

        ((EntityRendererAccessor) mc.entityRenderer).iriscr$hurtCamera(tickDelta);

        if (mc.gameSettings.viewBobbing) {
            ((EntityRendererAccessor) mc.entityRenderer).iriscr$applyBobbing(tickDelta);
        }
    }

    private boolean canRender(Camera camera, RenderGlobal gameRenderer) {
        Minecraft mc = Minecraft.getMinecraft();

        return ((EntityRendererAccessor) mc.entityRenderer).iriscr$getDebugViewDirection() <= 0 &&
               mc.gameSettings.thirdPersonView == 0 &&
               !camera.isSleeping() &&
               !mc.gameSettings.hideGUI &&
               !GameModeUtil.isSpectator() &&
               !RenderHandEvent.post();
    }

    public boolean isItemTranslucent(ItemStack heldItem) {
        if (heldItem == null || heldItem.isEmpty()) return false;
        final Item item = heldItem.getItem();

        if (item instanceof ItemBlock itemBlock) {
            final Block block = itemBlock.getBlock();
            if (block == null) return false;

            final Map<Block, BlockRenderLayer> blockTypeIds = BlockRenderingSettings.INSTANCE.getBlockTypeIds();
            final BlockRenderLayer override = blockTypeIds != null ? blockTypeIds.get(block) : null;
            final BlockRenderLayer layer = override != null ? override : BlockRenderLayer.valueOf(block.getRenderLayer().name());
            return layer == BlockRenderLayer.TRANSLUCENT;
        }

        return false;
    }

    public boolean isHandTranslucent(InteractionHand hand) {
        final ItemRendererAccessor renderer = (ItemRendererAccessor) Minecraft.getMinecraft().entityRenderer.itemRenderer;
        return isItemTranslucent(hand == InteractionHand.OFF_HAND ? renderer.iriscr$getOffHandItemToRender() : renderer.angelica$getItemToRender());
    }

    private ItemStack mainHandItem() {
        return ((ItemRendererAccessor) Minecraft.getMinecraft().entityRenderer.itemRenderer).angelica$getItemToRender();
    }

    public boolean isAnyHandTranslucent() {
        return isItemTranslucent(mainHandItem())
            || isHandTranslucent(InteractionHand.OFF_HAND);
    }

    public boolean isAnyHandSolid() {
        return !(isItemTranslucent(mainHandItem())
            && isHandTranslucent(InteractionHand.OFF_HAND));
    }

    public void renderSolid(float tickDelta, Camera camera, RenderGlobal gameRenderer, WorldRenderingPipeline pipeline) {
        forgeHandCancelled = false;
        if (ACTIVE || !IrisApi.getInstance().isShaderPackInUse() || !canRender(camera, gameRenderer)) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();

        ACTIVE = true;
        final WorldRenderingPhase previousPhase = pipeline.getPhase();

        final int stateDepth = GLSMAttribStack.pushState(StateSet.HAND);
        try {
            GbufferPrograms.setCutoutDefaults();

            GLSMBlend.disableBlend();
            GLSMBlend.defaultBlendFunc();

            pipeline.setPhase(WorldRenderingPhase.HAND_SOLID);

            boolean matrixPushed = false;
            boolean profilerSectionStarted = false;
            try {
                GLSMMatrices.glPushMatrix();
                matrixPushed = true;
                GLSMDepthStencilAlpha.glDepthMask(true); // actually write to the depth buffer, it's normally disabled at this point

                mc.profiler.startSection("iris_hand");
                profilerSectionStarted = true;
                try {
                    setupGlState(gameRenderer, camera, tickDelta);

                    GbufferPrograms.setBlockEntityDefaults();

                    renderingSolid = true;

                    forgeHandCancelled = ForgeHooksClient.renderFirstPersonHand(gameRenderer, tickDelta, mc.gameSettings.anaglyph ? EntityRenderer.anaglyphField : 2);
                    if (!forgeHandCancelled && isAnyHandSolid()) {
                        mc.entityRenderer.enableLightmap();
                        try {
                            mc.entityRenderer.itemRenderer.renderItemInFirstPerson(tickDelta);
                        } finally {
                            mc.entityRenderer.disableLightmap();
                        }
                    }
                } finally {
                    renderingSolid = false;

                    if (profilerSectionStarted) mc.profiler.endSection();
                }
            } finally {
                if (matrixPushed) {
                    GLSMMatrices.glPopMatrix();
                    resetProjectionMatrix();
                }
            }
        } finally {
            GLSMAttribStack.popStateTo(stateDepth);

            pipeline.setPhase(previousPhase);

            ACTIVE = false;
        }
    }

    public void renderTranslucent(float tickDelta, Camera camera, RenderGlobal gameRenderer, WorldRenderingPipeline pipeline) {
        if (ACTIVE || forgeHandCancelled || !IrisApi.getInstance().isShaderPackInUse() || !canRender(camera, gameRenderer) || !isAnyHandTranslucent()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();

        ACTIVE = true;
        final WorldRenderingPhase previousPhase = pipeline.getPhase();

        final int stateDepth = GLSMAttribStack.pushState(StateSet.HAND);
        try {
            GbufferPrograms.setCutoutDefaults();

            GLSMBlend.enableBlend();
            GLSMBlend.defaultBlendFunc();

            pipeline.setPhase(WorldRenderingPhase.HAND_TRANSLUCENT);

            boolean matrixPushed = false;
            boolean profilerSectionStarted = false;
            try {
                GLSMMatrices.glPushMatrix();
                matrixPushed = true;
                GLSMDepthStencilAlpha.glDepthMask(false);

                mc.profiler.startSection("iris_hand_translucent");
                profilerSectionStarted = true;
                try {
                    setupGlState(gameRenderer, camera, tickDelta);

                    GbufferPrograms.setBlockEntityDefaults();

                    mc.entityRenderer.enableLightmap();
                    try {
                        mc.entityRenderer.itemRenderer.renderItemInFirstPerson(tickDelta);
                    } finally {
                        mc.entityRenderer.disableLightmap();
                    }
                } finally {
                    if (profilerSectionStarted) mc.profiler.endSection();
                }
            } finally {
                if (matrixPushed) {
                    GLSMMatrices.glPopMatrix();
                    resetProjectionMatrix();
                }
            }
        } finally {
            GLSMAttribStack.popStateTo(stateDepth);

            pipeline.setPhase(previousPhase);

            ACTIVE = false;
        }
    }

    private void resetProjectionMatrix() {
        GLSMMatrices.glMatrixMode(GL11.GL_PROJECTION);
        GLSMMatrices.glLoadIdentity();
        GLSMMatrices.glMultMatrix(RenderingState.INSTANCE.getProjectionBuffer());
        GLSMMatrices.glMatrixMode(GL11.GL_MODELVIEW);
    }

    public boolean isActive() {
        return ACTIVE;
    }
}
