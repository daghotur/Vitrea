package net.coderbot.iris.uniforms;

import iriscr.platform.EndFlash112;
import lombok.Getter;

/**
 * Holds the current and previous-frame End flash intensity.
 */
@Getter
public class EndFlashStorage {
    private float lastEndFlash;
    private float currentEndFlash;

    public void tick() {
        lastEndFlash = currentEndFlash;
        currentEndFlash = EndFlash112.getIntensity(CapturedRenderingState.INSTANCE.getTickDelta());
    }

}
