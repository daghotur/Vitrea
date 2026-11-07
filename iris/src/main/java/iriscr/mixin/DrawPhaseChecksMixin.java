package iriscr.mixin;

import com.gtnewhorizons.angelica.glsm.GLSMDraws;
import iriscr.checks.WorldPassChecks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opt-in observation after GLSM has selected the actual program and uploaded native client arrays. */
@Mixin(value = GLSMDraws.class, remap = false)
public abstract class DrawPhaseChecksMixin {
    @Inject(method = "preDraw", at = @At("RETURN"))
    private static void iriscr$submitted(CallbackInfo ci) {
        WorldPassChecks.submitted();
    }
}
