package iriscr.platform;

import iriscr.mixin.TextureAtlasSpriteAccess;
import java.util.ArrayList;
import java.util.List;
import com.gtnewhorizons.angelica.compat.mojang.NativeImage;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.data.AnimationFrame;
import net.minecraft.client.resources.data.AnimationMetadataSection;

/** Converts generated PBR mip images to the native 1.12.2 per-frame storage. */
public final class AtlasSpriteFrames {
    public record Frames(List<int[][]> pixels, AnimationMetadataSection animation) {}

    public static Frames extract(NativeImage[] images, AnimationMetadataSection animation, int width, int height) {
        if (images.length == 0 || width <= 0 || height <= 0
                || images[0].getWidth() % width != 0 || images[0].getHeight() % height != 0) {
            throw new IllegalArgumentException("PBR image dimensions do not match its frame size");
        }
        int columns = images[0].getWidth() / width;
        int count = columns * (images[0].getHeight() / height);
        List<AnimationFrame> schedule = new ArrayList<>();
        if (animation.getFrameCount() == 0) {
            for (int i = 0; i < count; i++) schedule.add(new AnimationFrame(i, -1));
        } else {
            for (int i = 0; i < animation.getFrameCount(); i++) {
                int index = animation.getFrameIndex(i);
                if (index < 0 || index >= count) throw new IllegalArgumentException("Invalid PBR animation frame " + index);
                schedule.add(new AnimationFrame(index, animation.frameHasTime(i) ? animation.getFrameTimeSingle(i) : -1));
            }
        }
        List<int[][]> frames = new ArrayList<>(count);
        for (int frame = 0; frame < count; frame++) {
            int[][] levels = new int[images.length][];
            for (int level = 0; level < images.length; level++) {
                int w = Math.max(1, width >> level), h = Math.max(1, height >> level);
                int x = (frame % columns) * w, y = (frame / columns) * h;
                levels[level] = images[level].getRGB(x, y, w, h, null, 0, w);
            }
            frames.add(levels);
        }
        AnimationMetadataSection metadata = count == 1 && animation.getFrameCount() == 0 ? null
                : new AnimationMetadataSection(schedule, width, height, Math.max(1, animation.getFrameTime()), animation.isInterpolate());
        return new Frames(frames, metadata);
    }

    public static void load(TextureAtlasSprite sprite, NativeImage[] images, AnimationMetadataSection animation, int width, int height) {
        Frames frames = extract(images, animation, width, height);
        sprite.setIconWidth(width);
        sprite.setIconHeight(height);
        sprite.setFramesTextureData(frames.pixels());
        TextureAtlasSpriteAccess access = (TextureAtlasSpriteAccess) sprite;
        access.iriscr$setAnimationMetadata(frames.animation());
        access.iriscr$setFrameCounter(0);
        access.iriscr$setTickCounter(0);
    }
    private AtlasSpriteFrames() {}
}
