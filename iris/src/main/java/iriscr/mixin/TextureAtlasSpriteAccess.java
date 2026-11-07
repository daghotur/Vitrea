package iriscr.mixin;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextureAtlasSprite.class)
public interface TextureAtlasSpriteAccess {
    @Accessor("animationMetadata") AnimationMetadataSection iriscr$getAnimationMetadata();
    @Accessor("animationMetadata") void iriscr$setAnimationMetadata(AnimationMetadataSection value);
    @Accessor("frameCounter") int iriscr$getFrameCounter();
    @Accessor("frameCounter") void iriscr$setFrameCounter(int value);
    @Accessor("tickCounter") int iriscr$getTickCounter();
    @Accessor("tickCounter") void iriscr$setTickCounter(int value);
}
