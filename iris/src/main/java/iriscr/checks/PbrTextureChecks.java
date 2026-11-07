package iriscr.checks;

import com.gtnewhorizons.angelica.compat.mojang.NativeImage;
import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import iriscr.mixin.TextureAtlasSpriteAccess;
import iriscr.mixin.TextureMapAccess;
import iriscr.platform.AtlasSpriteFrames;
import iriscr.platform.PbrAnimationState;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.coderbot.iris.texture.format.LabPBRTextureFormat;
import net.coderbot.iris.texture.pbr.PBRAtlasHolder;
import net.coderbot.iris.texture.pbr.PBRResourceIndex;
import net.coderbot.iris.texture.pbr.PBRSpriteHolder;
import net.coderbot.iris.texture.pbr.PBRTextureHolder;
import net.coderbot.iris.texture.pbr.PBRTextureManager;
import net.coderbot.iris.texture.pbr.PBRType;
import net.coderbot.iris.texture.pbr.TextureAtlasExtension;
import net.coderbot.iris.texture.pbr.TextureAtlasSpriteExtension;
import net.coderbot.iris.texture.pbr.loader.AtlasPBRLoader;
import net.coderbot.iris.texture.pbr.loader.PBRTextureLoader;
import net.coderbot.iris.texture.pbr.loader.PBRTextureLoaderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.data.AnimationFrame;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import net.minecraft.client.resources.data.IMetadataSection;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.taumc.celeritas.impl.extensions.SpriteExtension;

/** Opt-in checks of real native PBR atlas upload, mip pixels, Celeritas animation scheduling, and texture deletion. */
public final class PbrTextureChecks {
    private static final Logger LOG = LogManager.getLogger("iriscr-checks");

    public static void data() {
        final AnimationMetadataSection source = animation(2, 3);
        final AnimationMetadataSection target = animation(1, 1, 1);
        require(PbrAnimationState.elapsed(source, 1, 2) == 4, "elapsed native animation ticks");
        require(PbrAnimationState.at(target, 4).equals(new PbrAnimationState.Position(1, 0)), "PBR shorter cycle wraps after adding subframe ticks");
        require(PbrAnimationState.at(source, 6).equals(new PbrAnimationState.Position(0, 1)), "PBR longer duration");
        require(PbrAnimationState.at(source, 5).equals(new PbrAnimationState.Position(0, 0)), "PBR cycle boundary");
        require(PbrAnimationState.elapsed(animation(2, 2), 0, 1, 5) == 5, "elapsed base ticks include completed cycle");
        require(PbrAnimationState.elapsed(animation(2, 2), 1, 1, 1) == 3, "elapsed base ticks retain initial offset");
        final LabPBRTextureFormat format = new LabPBRTextureFormat("lab-pbr", "1.3");
        require(format.getDefines().contains("MC_TEXTURE_FORMAT_LAB_PBR_1_3"), "native LabPBR format define");
        require(!format.canInterpolateValues(PBRType.SPECULAR) && format.canInterpolateValues(PBRType.NORMAL), "discrete LabPBR specular channels");
    }

    public static void run() throws IOException {
        data();
        final Minecraft mc = Minecraft.getMinecraft();
        require(mc.getTextureMapBlocks() instanceof TextureAtlasExtension, "native TextureMap PBR holder mixin");
        for (TextureAtlasSprite sprite : ((TextureMapAccess) mc.getTextureMapBlocks()).iriscr$getUploadedSprites().values()) {
            require(sprite instanceof TextureAtlasSpriteExtension, "native sprite PBR holder mixin: " + sprite.getIconName());
        }
        final int previousRead = GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        final int previousDraw = GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        final int previousUnit = GLSMQueries.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GLSMTextures.glActiveTexture(GL13.GL_TEXTURE0);
        final int previousTexture = GLSMQueries.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        final TextureMap atlas = new TextureMap("textures");
        final PBRTextureLoader<TextureMap> originalLoader = PBRTextureLoaderRegistry.INSTANCE.getLoader(TextureMap.class);
        final Resources resources = new Resources();
        int readFramebuffer = 0;
        int drawFramebuffer = 0;
        int albedo = -1;
        try {
            atlas.setMipmapLevels(1);
            albedo = atlas.getGlTextureId();
            TextureUtil.allocateTextureImpl(albedo, 1, 12, 4);
            final TextureAtlasSprite solid = new Sprite("iriscr:solid");
            final TextureAtlasSprite animated = new Sprite("iriscr:animated");
            final TextureAtlasSprite lateSprite = new Sprite("iriscr:latecycle");
            solid.setIconWidth(4); solid.setIconHeight(4);
            solid.setFramesTextureData(java.util.Collections.singletonList(new int[][]{filled(16, 0xffffffff), filled(4, 0xffffffff)}));
            solid.initSprite(12, 4, 0, 0, false);
            final NativeImage animation = new NativeImage(2, 4, false);
            animation.setRGB(0, 0, 2, 4, filled(8, 0xffffffff), 0, 2);
            AtlasSpriteFrames.load(animated, new NativeImage[]{animation, new NativeImage(1, 2, false)}, animation(2, 3), 2, 2);
            animated.initSprite(12, 4, 4, 0, false);
            final NativeImage lateImage = new NativeImage(2, 4, false);
            lateImage.setRGB(0, 0, 2, 4, filled(8, 0xffffffff), 0, 2);
            AtlasSpriteFrames.load(lateSprite, new NativeImage[]{lateImage, new NativeImage(1, 2, false)}, animation(2, 2), 2, 2);
            lateSprite.initSprite(12, 4, 8, 0, false);
            for (int tick = 0; tick < 5; tick++) lateSprite.updateAnimation();
            require(((TextureAtlasSpriteAccess) lateSprite).iriscr$getFrameCounter() == 0
                && ((TextureAtlasSpriteAccess) lateSprite).iriscr$getTickCounter() == 1
                && ((TextureAtlasSpriteExtension) lateSprite).iriscr$getAnimationTicks() == 5,
                "base animation wrapped before lazy PBR creation");
            final TextureMapAccess access = (TextureMapAccess) atlas;
            access.iriscr$getUploadedSprites().put(solid.getIconName(), solid);
            access.iriscr$getUploadedSprites().put(animated.getIconName(), animated);
            access.iriscr$getUploadedSprites().put(lateSprite.getIconName(), lateSprite);
            access.iriscr$getAnimatedSprites().add(animated);
            resources.image("textures/solid_n.png", 4, 4, filled(16, 0xffff0000), null);
            resources.image("textures/solid_s.png", 4, 4, filled(16, 0xff00ff00), null);
            resources.image("textures/animated_n.png", 2, 4, new int[]{0xff0000ff, 0xff0000ff, 0xff0000ff, 0xff0000ff,
                0xffffff00, 0xffffff00, 0xffffff00, 0xffffff00}, animation(2, 3));
            resources.image("textures/animated_s.png", 2, 4, new int[]{0xffff00ff, 0xffff00ff, 0xffff00ff, 0xffff00ff,
                0xff00ffff, 0xff00ffff, 0xff00ffff, 0xff00ffff}, animation(2, 3));
            resources.image("textures/latecycle_n.png", 2, 6, filled(12, 0xff8080ff), animation(2, 2, 2));
            final ResourceLocation late = new ResourceLocation("iriscr:textures/late_n.png");
            require(!PBRResourceIndex.mayExist(resources, late), "negative PBR resource lookup");
            resources.image("textures/late_n.png", 1, 1, filled(1, -1), null);
            require(!PBRResourceIndex.mayExist(resources, late), "negative lookup cached until reload");
            PBRResourceIndex.start(resources);
            require(PBRResourceIndex.mayExist(resources, late), "reload invalidates missing-resource answer");
            final AtlasPBRLoader loader = new AtlasPBRLoader();
            PBRTextureLoaderRegistry.INSTANCE.register(TextureMap.class, (base, ignored, consumer) -> loader.load(base, resources, consumer));
            readFramebuffer = GLSMFramebuffer.glGenFramebuffers();
            drawFramebuffer = GLSMFramebuffer.glGenFramebuffers();
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFramebuffer);
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFramebuffer);
            final PBRTextureHolder holder = PBRTextureManager.INSTANCE.getOrLoadHolder(albedo);
            require(GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) == readFramebuffer
                && GLSMQueries.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) == drawFramebuffer,
                "PBR loader preserved separate read/draw framebuffer bindings");
            require(PBRTextureManager.INSTANCE.hasLoadedPbrTextures(albedo), "PBR atlas loader selected");
            require(holder.getNormalTexture() instanceof net.coderbot.iris.texture.pbr.PBRAtlasTexture
                && holder.getSpecularTexture() instanceof net.coderbot.iris.texture.pbr.PBRAtlasTexture, "both PBR atlases allocated");
            final int normal = holder.getNormalTexture().getGlTextureId(), specular = holder.getSpecularTexture().getGlTextureId();
            final PBRSpriteHolder paired = ((TextureAtlasSpriteExtension) animated).getPBRHolder();
            final PBRSpriteHolder latePair = ((TextureAtlasSpriteExtension) lateSprite).getPBRHolder();
            require(latePair != null && latePair.getNormalSprite() != null
                && ((TextureAtlasSpriteAccess) latePair.getNormalSprite()).iriscr$getFrameCounter() == 2
                && ((TextureAtlasSpriteAccess) latePair.getNormalSprite()).iriscr$getTickCounter() == 1,
                "lazy PBR animation preserved completed base cycles with a different cycle length");
            require(paired != null && paired.getNormalSprite() != null && paired.getSpecularSprite() != null, "PBR sprite counterparts attached");
            require(paired.getNormalSprite().getOriginX() == animated.getOriginX() && paired.getNormalSprite().getOriginY() == animated.getOriginY(),
                "native no-gutter atlas origins");
            require(pixel(readFramebuffer, normal, 0, 0, 0) == 0xff0000ff, "normal atlas colour upload");
            require(pixel(readFramebuffer, normal, 1, 0, 0) == 0xff0000ff, "normal mip upload");
            require(pixel(readFramebuffer, specular, 0, 0, 0) == 0x00ff00ff, "specular atlas colour upload");
            require(pixel(readFramebuffer, normal, 0, 7, 3) == PBRType.NORMAL.getDefaultValue(), "unpopulated normal slot default");
            require(pixel(readFramebuffer, specular, 1, 3, 1) == PBRType.SPECULAR.getDefaultValue(), "unpopulated specular mip default");
            final boolean visibleOnly = org.taumc.celeritas.CeleritasVintage.options().performance.animateOnlyVisibleTextures;
            final long before = ((TextureAtlasSpriteExtension) animated).iriscr$getAnimationTicks();
            if (visibleOnly) {
                ((SpriteExtension) animated).celeritas$shouldUpdate();
                atlas.updateAnimations();
                require(((TextureAtlasSpriteExtension) animated).iriscr$getAnimationTicks() == before,
                    "Celeritas skipped hidden base sprite");
                require(((TextureAtlasSpriteAccess) paired.getNormalSprite()).iriscr$getTickCounter() == 0,
                    "hidden PBR sprite must not advance separately");
            }
            for (int tick = 0; tick < 2; tick++) {
                ((SpriteExtension) animated).celeritas$markActive();
                atlas.updateAnimations();
            }
            require(((TextureAtlasSpriteAccess) animated).iriscr$getFrameCounter() == 1
                && ((TextureAtlasSpriteAccess) paired.getNormalSprite()).iriscr$getFrameCounter() == 1
                && ((TextureAtlasSpriteAccess) paired.getSpecularSprite()).iriscr$getFrameCounter() == 1,
                "albedo/normal/specular frame clocks stay aligned after visibility flag consumed");
            require(pixel(readFramebuffer, normal, 0, 4, 0) == 0xffff00ff, "normal animation reached second frame");
            require(pixel(readFramebuffer, specular, 0, 4, 0) == 0x00ffffff, "specular animation reached second frame");
            require(resources.open == 0, "all PBR resource streams closed");
            final PBRAtlasHolder atlasHolder = ((TextureAtlasExtension) atlas).getPBRHolder();
            atlas.deleteGlTexture();
            require(!GLSMTextures.glIsTexture(normal) && !GLSMTextures.glIsTexture(specular), "base deletion freed PBR GL objects");
            require(atlasHolder.getNormalAtlas() == null && atlasHolder.getSpecularAtlas() == null
                && paired.getNormalSprite() == null && paired.getSpecularSprite() == null, "base deletion detached atlas/sprite counterparts");
            LOG.info("IR6 PBR verified: normal/specular atlas+native mip pixels, default slots, hidden/visible animation clocks, resource-cache reset, closed streams, base-delete ownership");
        } finally {
            if (albedo >= 0) PBRTextureManager.INSTANCE.onDeleteTexture(albedo);
            atlas.deleteGlTexture();
            if (readFramebuffer != 0) GLSMFramebuffer.glDeleteFramebuffers(readFramebuffer);
            if (drawFramebuffer != 0) GLSMFramebuffer.glDeleteFramebuffers(drawFramebuffer);
            PBRTextureLoaderRegistry.INSTANCE.register(TextureMap.class, originalLoader);
            PBRResourceIndex.start(mc.getResourceManager());
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
            GLSMFramebuffer.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
            GLSMTextures.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GLSMTextures.glActiveTexture(previousUnit);
        }
    }

    private static int pixel(int framebuffer, int texture, int level, int x, int y) {
        final int previous = GLSMQueries.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, framebuffer);
        GLSMFramebuffer.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, level);
        GLSMFramebuffer.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);
        final ByteBuffer rgba = BufferUtils.createByteBuffer(4);
        GLSMFramebuffer.glReadPixels(x, y, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba);
        GLSMFramebuffer.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
        return (rgba.get(0) & 255) << 24 | (rgba.get(1) & 255) << 16 | (rgba.get(2) & 255) << 8 | (rgba.get(3) & 255);
    }

    private static AnimationMetadataSection animation(int... durations) {
        final java.util.ArrayList<AnimationFrame> frames = new java.util.ArrayList<>();
        for (int i = 0; i < durations.length; i++) frames.add(new AnimationFrame(i, durations[i]));
        return new AnimationMetadataSection(frames, -1, -1, 1, false);
    }

    private static int[] filled(int count, int colour) {
        final int[] data = new int[count];
        java.util.Arrays.fill(data, colour);
        return data;
    }

    private static void require(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }

    private static final class Sprite extends TextureAtlasSprite {
        private Sprite(String name) { super(name); }
    }

    private static final class Resources implements IResourceManager {
        private record Image(byte[] bytes, AnimationMetadataSection animation) {}
        private final Map<ResourceLocation, Image> images = new HashMap<>();
        private int open;

        private void image(String path, int width, int height, int[] pixels, AnimationMetadataSection animation) throws IOException {
            final BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, width, height, pixels, 0, width);
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(image, "png", bytes);
            images.put(new ResourceLocation("iriscr", path), new Image(bytes.toByteArray(), animation));
        }

        @Override public Set<String> getResourceDomains() { return Set.of("iriscr"); }
        @Override public List<IResource> getAllResources(ResourceLocation location) throws IOException { return List.of(getResource(location)); }
        @Override public IResource getResource(ResourceLocation location) throws IOException {
            final Image image = images.get(location);
            if (image == null) throw new FileNotFoundException(location.toString());
            open++;
            return new IResource() {
                private boolean closed;
                @Override public ResourceLocation getResourceLocation() { return location; }
                @Override public InputStream getInputStream() { return new ByteArrayInputStream(image.bytes()); }
                @Override public boolean hasMetadata() { return image.animation() != null; }
                @SuppressWarnings("unchecked")
                @Override public <T extends IMetadataSection> T getMetadata(String section) {
                    return section.equals("animation") ? (T) image.animation() : null;
                }
                @Override public String getResourcePackName() { return "iriscr-pbr-check"; }
                @Override public void close() { if (!closed) { open--; closed = true; } }
            };
        }
    }

    private PbrTextureChecks() {}
}
