package iriscr.mixin;

import iriscr.platform.IrisBootstrap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import java.io.File;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameSettings.class)
public abstract class GameSettingsInitMixin {
    @Inject(method = "<init>(Lnet/minecraft/client/Minecraft;Ljava/io/File;)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/settings/GameSettings;loadOptions()V", shift = At.Shift.BEFORE))
    private void iriscr$early(Minecraft minecraft, File gameDirectory, CallbackInfo ci) { IrisBootstrap.early(); }
}
