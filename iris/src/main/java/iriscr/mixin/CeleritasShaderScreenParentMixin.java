package iriscr.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.taumc.celeritas.impl.gui.CeleritasVideoOptionsScreen;

/** forge122's anonymous controller passed itself instead of its enclosing GuiScreen. */
@Mixin(targets = "org.taumc.celeritas.impl.gui.CeleritasVideoOptionsScreen$1", remap = false)
public abstract class CeleritasShaderScreenParentMixin {
    @Shadow @Final CeleritasVideoOptionsScreen this$0;

    @ModifyArg(method = "lambda$createExtraTabs$1", at = @At(value = "INVOKE",
        target = "Lorg/embeddedt/embeddium/impl/render/ShaderModBridge;openShaderScreen(Ljava/lang/Object;)Ljava/lang/Object;"),
        index = 0, remap = false)
    private Object iriscr$screenParent(Object controller) { return this$0; }
}
