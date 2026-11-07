package net.coderbot.iris.texture.pbr;

import org.jetbrains.annotations.Nullable;

public interface TextureAtlasSpriteExtension {
	@Nullable
	PBRSpriteHolder getPBRHolder();

	PBRSpriteHolder getOrCreatePBRHolder();

    /** Actual native animation ticks; Celeritas may skip the base sprite while it is invisible. */
    long iriscr$getAnimationTicks();
}
