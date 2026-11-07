package glsmspike.mixin;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnewhorizons.angelica.glsm.hooks.GLSMHooks;
import com.gtnewhorizons.angelica.glsm.hooks.GLSMInitConfig;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Инициализация GLSM на возврате из OpenGlHelper#initializeTextures (SPIKE.md §3.1 Р-6, образец Umbra). */
@Mixin(value = OpenGlHelper.class, priority = 100)
public class GlsmInitMixin {

    @Inject(method = "initializeTextures", at = @At("RETURN"))
    private static void glsmspike$initializeGLStateManager(CallbackInfo ci) {
        GLStateManager.setDrawableGL(Display.getDrawable());
        GLStateManager.initialize(GLSMInitConfig.builder().build());

        GLSMHooks.LIGHTMAP_COORDS.addListener(event -> {
            OpenGlHelper.lastBrightnessX = event.x;
            OpenGlHelper.lastBrightnessY = event.y;
        });
    }
}
