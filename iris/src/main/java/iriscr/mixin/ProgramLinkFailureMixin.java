package iriscr.mixin;

import com.gtnewhorizons.angelica.glsm.CompatUniformManager;
import com.gtnewhorizons.angelica.glsm.GLSMPrograms;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Uniform locations are undefined after failed linking; querying them raises GL_INVALID_OPERATION. */
@Mixin(value = GLSMPrograms.class, remap = false)
public abstract class ProgramLinkFailureMixin {
    @Redirect(method = "glLinkProgram", at = @At(value = "INVOKE",
        target = "Lcom/gtnewhorizons/angelica/glsm/CompatUniformManager;onLinkProgram(I)V"), remap = false)
    private static void iriscr$linkedUniformsOnly(int program) {
        if (GLSMPrograms.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_TRUE) {
            CompatUniformManager.onLinkProgram(program);
        }
    }
}
