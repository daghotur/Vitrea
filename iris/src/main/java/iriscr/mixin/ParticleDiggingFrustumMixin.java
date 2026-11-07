package iriscr.mixin;

import iriscr.platform.ParticleFrustumCulling;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleDigging;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleDigging.class)
public abstract class ParticleDiggingFrustumMixin extends Particle {
    protected ParticleDiggingFrustumMixin(World world, double x, double y, double z) {
        super(world, x, y, z);
    }

    @Inject(method = "renderParticle", at = @At("HEAD"), cancellable = true)
    private void iriscr$cullDiggingParticle(BufferBuilder buffer, Entity entity, float partialTicks,
                                           float rotationX, float rotationZ, float rotationYZ,
                                           float rotationXY, float rotationXZ, CallbackInfo ci) {
        Viewport viewport = ParticleFrustumCulling.getViewport(entity);
        if (viewport == null || !ParticleDigging.class.equals(getClass()) || world != entity.world) return;

        // Match the float coordinates written by ParticleDigging, including the interpolated render origin.
        float x = (float) (prevPosX + (posX - prevPosX) * partialTicks - interpPosX);
        float y = (float) (prevPosY + (posY - prevPosY) * partialTicks - interpPosY);
        float z = (float) (prevPosZ + (posZ - prevPosZ) * partialTicks - interpPosZ);
        float halfSize = 0.1F * particleScale;
        float rightX = Math.abs(rotationX * halfSize);
        float rightZ = Math.abs(rotationYZ * halfSize);
        float upX = Math.abs(rotationXY * halfSize);
        float upY = Math.abs(rotationZ * halfSize);
        float upZ = Math.abs(rotationXZ * halfSize);

        if (ParticleFrustumCulling.shouldCull(viewport,
            interpPosX + Math.nextDown(x - rightX - upX),
            interpPosY + Math.nextDown(y - upY),
            interpPosZ + Math.nextDown(z - rightZ - upZ),
            interpPosX + Math.nextUp(x + rightX + upX),
            interpPosY + Math.nextUp(y + upY),
            interpPosZ + Math.nextUp(z + rightZ + upZ))) {
            ci.cancel();
        }
    }
}
