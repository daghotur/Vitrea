package iriscr.mixin;

import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import java.nio.IntBuffer;
import net.coderbot.iris.rendertarget.IRenderTargetExt;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Iris samples and copies Minecraft's depth, so framebuffers attach a depth texture where 1.12.2 attaches a depth
 * renderbuffer; buffer versions tell Iris when the textures were recreated.
 */
@Mixin(Framebuffer.class)
public abstract class FramebufferDepthTextureMixin implements IRenderTargetExt {
    @Unique private int iris$depthBufferVersion;
    @Unique private int iris$colorBufferVersion;
    @Unique private int iris$depthTextureId = -1;

    @Shadow public boolean useDepth;
    @Shadow(remap = false) private boolean stencilEnabled;

    @Inject(method = "deleteFramebuffer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/shader/Framebuffer;unbindFramebuffer()V", shift = At.Shift.AFTER))
    private void iriscr$bufferVersions(CallbackInfo ci) {
        iris$depthBufferVersion++;
        iris$colorBufferVersion++;
    }

    @Inject(method = "deleteFramebuffer", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/shader/Framebuffer;depthBuffer:I", ordinal = 0))
    private void iriscr$deleteDepthTexture(CallbackInfo ci) {
        if (iris$depthTextureId > -1) {
            GLSMTextures.glDeleteTextures(iris$depthTextureId);
            iris$depthTextureId = -1;
        }
    }

    // No depth renderbuffer: the texture below replaces it
    @Redirect(method = "createFramebuffer", at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/shader/Framebuffer;useDepth:Z"))
    private boolean iriscr$noDepthRenderbuffer(Framebuffer framebuffer) {
        return false;
    }

    @Inject(method = "createFramebuffer", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/shader/Framebuffer;framebufferClear()V", ordinal = 1))
    private void iriscr$depthTexture(int width, int height, CallbackInfo ci) {
        if (!useDepth) return;
        iris$depthTextureId = GLSMTextures.glGenTextures();
        GLSMTextures.glBindTexture(GL11.GL_TEXTURE_2D, iris$depthTextureId);
        GLSMTextures.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GLSMTextures.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GLSMTextures.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
        GLSMTextures.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
        GLSMTextures.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, 0);
        if (stencilEnabled) {
            GLSMTextures.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH24_STENCIL8, width, height, 0, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8, (IntBuffer) null);
            GLSMFramebuffer.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL11.GL_TEXTURE_2D, iris$depthTextureId, 0);
        } else {
            GLSMTextures.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, width, height, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (IntBuffer) null);
            GLSMFramebuffer.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, iris$depthTextureId, 0);
        }
    }

    @Override
    public int iris$getDepthBufferVersion() {
        return iris$depthBufferVersion;
    }

    @Override
    public int iris$getColorBufferVersion() {
        return iris$colorBufferVersion;
    }

    @Override
    public int iris$getDepthTextureId() {
        return iris$depthTextureId;
    }
}
