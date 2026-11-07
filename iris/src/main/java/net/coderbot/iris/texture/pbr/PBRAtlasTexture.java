package net.coderbot.iris.texture.pbr;

import com.gtnewhorizons.angelica.compat.mojang.AutoClosableAbstractTexture;
import iriscr.config.IrisSettings;
import com.gtnewhorizons.angelica.glsm.profiling.DebugCounters;
import lombok.Getter;
import net.coderbot.iris.Iris;
import net.coderbot.iris.texture.pbr.loader.AtlasPBRLoader;
import net.coderbot.iris.texture.util.TextureExporter;
import net.coderbot.iris.texture.util.TextureManipulationUtil;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import net.minecraft.crash.CrashReport;
import net.minecraft.crash.CrashReportCategory;
import net.minecraft.util.ReportedException;
import net.minecraft.util.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PBRAtlasTexture extends AutoClosableAbstractTexture {
	protected final TextureMap texMap;
	@Getter
    protected final PBRType type;
	protected final ResourceLocation id;
	protected final Map<ResourceLocation, TextureAtlasSprite> sprites = new HashMap<>();
    protected final List<AtlasPBRLoader.PBRTextureAtlasSprite> animatedSprites = new ArrayList<>();
    private final Map<TextureAtlasSprite, Long> animationTicks = new java.util.IdentityHashMap<>();

	public PBRAtlasTexture(TextureMap textureMap, PBRType type) {
		this.texMap = textureMap;
		this.type = type;
		id = type.appendToFileLocation(TextureMap.LOCATION_BLOCKS_TEXTURE);

	}

    public ResourceLocation getAtlasId() {
		return id;
	}

	public void addSprite(AtlasPBRLoader.PBRTextureAtlasSprite sprite) {
		sprites.put(iriscr.platform.AtlasLocations.image(texMap, new ResourceLocation(sprite.getIconName())), sprite);
        if (sprite.hasAnimationMetadata()) {
            animatedSprites.add(sprite);
            animationTicks.put(sprite, ((TextureAtlasSpriteExtension) sprite.getBaseSprite()).iriscr$getAnimationTicks());
        }
	}

	@Nullable
	public TextureAtlasSprite getSprite(ResourceLocation id) {
		return sprites.get(id);
	}

	public void clear() {
        for (TextureAtlasSprite sprite : sprites.values()) {
            final TextureAtlasSprite base = ((AtlasPBRLoader.PBRTextureAtlasSprite) sprite).getBaseSprite();
            final PBRSpriteHolder holder = ((TextureAtlasSpriteExtension) base).getPBRHolder();
            if (holder == null) continue;
            if (holder.getNormalSprite() == sprite) holder.setNormalSprite(null);
            if (holder.getSpecularSprite() == sprite) holder.setSpecularSprite(null);
        }
        sprites.clear();
        animatedSprites.clear();
        animationTicks.clear();
	}

	public void upload(int atlasWidth, int atlasHeight, int mipLevel, float anisotropicFiltering) {
		final int glId = getGlTextureId();
		TextureUtil.allocateTextureImpl(glId, mipLevel, atlasWidth, atlasHeight);
		TextureManipulationUtil.fillWithColor(glId, mipLevel, type.getDefaultValue());

		for (TextureAtlasSprite sprite : sprites.values()) {
			try {
				uploadSprite(sprite);
			} catch (Exception e) {
				CrashReport crashReport = CrashReport.makeCrashReport(e, "Stitching texture atlas");
				CrashReportCategory crashReportCategory = crashReport.makeCategory("Texture being stitched together");
				crashReportCategory.addCrashSection("Atlas path", id);
				crashReportCategory.addCrashSection("Sprite", sprite);
				throw new ReportedException(crashReport);
			}
		}

        {
			final PBRAtlasHolder pbrHolder = ((TextureAtlasExtension) texMap).getOrCreatePBRHolder();
			switch (type) {
			case NORMAL:
				pbrHolder.setNormalAtlas(this);
				break;
			case SPECULAR:
				pbrHolder.setSpecularAtlas(this);
				break;
			}
		}

		if (IrisSettings.enablePBRDebug) {
			TextureExporter.exportTextures("pbr_debug/atlas", id.getNamespace() + "_" + id.getPath().replace("/", "_") + ".png", glId, mipLevel, atlasWidth, atlasHeight);
		}
	}

	public boolean tryUpload(int atlasWidth, int atlasHeight, int mipLevel, float anisotropicFiltering) {
		try {
			upload(atlasWidth, atlasHeight, mipLevel, anisotropicFiltering);
			return true;
		} catch (Exception t) {
            Iris.logger.error("Could not upload PBR texture", t);
            close();
			return false;
		}
	}

    @Override
    public void loadTexture(IResourceManager manager) throws IOException {
        // todo
    }

    protected void uploadSprite(TextureAtlasSprite sprite) {
		final AnimationMetadataSection metadata = ((iriscr.mixin.TextureAtlasSpriteAccess) sprite).iriscr$getAnimationMetadata();
		if (metadata != null && metadata.getFrameCount() > 0) {
			final int frameCount = sprite.getFrameCount();
			for (int frame = ((iriscr.mixin.TextureAtlasSpriteAccess) sprite).iriscr$getFrameCounter(); frame >= 0; frame--) {
				final int frameIndex = metadata.getFrameIndex(frame);
				if (frameIndex >= 0 && frameIndex < frameCount) {
                    TextureUtil.uploadTextureMipmap(sprite.getFrameTextureData(frameIndex), sprite.getIconWidth(), sprite.getIconHeight(), sprite.getOriginX(), sprite.getOriginY(), false, false);
					return;
				}
			}
		}
		TextureUtil.uploadTextureMipmap(sprite.getFrameTextureData(0), sprite.getIconWidth(), sprite.getIconHeight(), sprite.getOriginX(), sprite.getOriginY(), false, false);
	}

    public void cycleAnimationFrames() {
        bind();
        int updated = 0;
        for (AtlasPBRLoader.PBRTextureAtlasSprite sprite : animatedSprites) {
            final TextureAtlasSprite base = sprite.getBaseSprite();
            if (base.hasAnimationMetadata()) {
                final long current = ((TextureAtlasSpriteExtension) base).iriscr$getAnimationTicks();
                final long previous = animationTicks.get(sprite);
                if (current == previous) continue;
                for (long tick = previous; tick < current; tick++) sprite.updateAnimation();
                animationTicks.put(sprite, current);
            } else {
                // A PBR animation on a static base has its own clock; it cannot consume Celeritas's one-shot base flag.
                sprite.updateAnimation();
            }
            updated++;
        }
        DebugCounters.PBR_ANIM_UPDATES.add(updated);
        DebugCounters.PBR_ANIM_DRY_RUNS.add(animatedSprites.size() - updated);
    }

	@Override
	public void close() {
		final PBRAtlasHolder pbrHolder = ((TextureAtlasExtension) texMap).getPBRHolder();
		if (pbrHolder != null) {
            switch (type) {
                case NORMAL -> { if (pbrHolder.getNormalAtlas() == this) pbrHolder.setNormalAtlas(null); }
                case SPECULAR -> { if (pbrHolder.getSpecularAtlas() == this) pbrHolder.setSpecularAtlas(null); }
            }
		}

        clear();
        super.close();
	}
}
