package iriscr.platform;

import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.ResourceLocation;

public final class AtlasLocations {
    public static ResourceLocation image(TextureMap atlas, ResourceLocation sprite) {
        return new ResourceLocation(sprite.getNamespace(), atlas.getBasePath() + "/" + sprite.getPath() + ".png");
    }
    private AtlasLocations() {}
}
