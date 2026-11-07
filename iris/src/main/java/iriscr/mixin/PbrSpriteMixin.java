package iriscr.mixin;

import net.coderbot.iris.texture.pbr.PBRSpriteHolder;
import net.coderbot.iris.texture.pbr.TextureAtlasSpriteExtension;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Owns a native sprite's PBR counterparts and counts actual animation ticks after Celeritas visibility filtering. */
@Mixin(TextureAtlasSprite.class)
public abstract class PbrSpriteMixin implements TextureAtlasSpriteExtension {
    @Unique private PBRSpriteHolder iriscr$pbrHolder;
    @Unique private long iriscr$animationTicks;

    @Override public PBRSpriteHolder getPBRHolder() { return iriscr$pbrHolder; }

    @Override public PBRSpriteHolder getOrCreatePBRHolder() {
        if (iriscr$pbrHolder == null) iriscr$pbrHolder = new PBRSpriteHolder();
        return iriscr$pbrHolder;
    }

    @Override public long iriscr$getAnimationTicks() { return iriscr$animationTicks; }

    @Inject(method = "updateAnimation", at = @At("TAIL"))
    private void iriscr$animationAdvanced(CallbackInfo ci) {
        iriscr$animationTicks++;
    }

    @Inject(method = "resetSprite", at = @At("RETURN"))
    private void iriscr$resetAnimationClock(CallbackInfo ci) {
        iriscr$animationTicks = 0;
    }
}
