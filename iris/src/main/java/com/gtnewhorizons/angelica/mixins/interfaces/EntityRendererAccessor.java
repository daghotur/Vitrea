package com.gtnewhorizons.angelica.mixins.interfaces;

import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(EntityRenderer.class)
public interface EntityRendererAccessor {
    @Invoker("getNightVisionBrightness")
    float invokeGetNightVisionBrightness(EntityLivingBase entityPlayer, float partialTicks);

    /**
     * Get the lightmap texture for shader binding.
     */
    @Accessor("lightmapTexture") DynamicTexture getLightmapTexture();

    /** Drives the rain and snow texture scroll. */
    @Accessor("rendererUpdateCount") int getRendererUpdateCount();
    @Accessor("cameraZoom") double iriscr$getCameraZoom();
    @Accessor("cameraYaw") double iriscr$getCameraYaw();
    @Accessor("cameraPitch") double iriscr$getCameraPitch();
    @Accessor("farPlaneDistance") float iriscr$getFarPlaneDistance();
    @Accessor("debugViewDirection") int iriscr$getDebugViewDirection();
    @Invoker("getFOVModifier") float iriscr$getFov(float partialTicks, boolean useSetting);
    @Invoker("hurtCameraEffect") void iriscr$hurtCamera(float partialTicks);
    @Invoker("applyBobbing") void iriscr$applyBobbing(float partialTicks);
}
