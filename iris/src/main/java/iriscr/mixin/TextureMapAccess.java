package iriscr.mixin;

import java.util.Map;
import java.util.List;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextureMap.class)
public interface TextureMapAccess {
    @Accessor("mapUploadedSprites") Map<String, TextureAtlasSprite> iriscr$getUploadedSprites();
    @Accessor("listAnimatedSprites") List<TextureAtlasSprite> iriscr$getAnimatedSprites();
}
