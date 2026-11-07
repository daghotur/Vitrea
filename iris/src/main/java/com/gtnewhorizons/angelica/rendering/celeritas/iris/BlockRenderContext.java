package com.gtnewhorizons.angelica.rendering.celeritas.iris;

/**
 * The block whose quads an Iris terrain encoder is writing. One instance belongs to a chunk build context; quads may
 * only be written while it is armed, so a quad can never inherit the previous block's values.
 */
public class BlockRenderContext {
    public int localPosX, localPosY, localPosZ;
    public int blockId = -1;
    public byte renderType;
    public byte lightValue;
    private boolean armed;

    public void set(int localX, int localY, int localZ, int blockId, int renderType, int lightValue) {
        this.localPosX = localX;
        this.localPosY = localY;
        this.localPosZ = localZ;
        this.blockId = blockId;
        this.renderType = (byte) renderType;
        this.lightValue = (byte) lightValue;
        this.armed = true;
    }

    public void reset() {
        blockId = -1;
        renderType = 0;
        lightValue = 0;
        armed = false;
    }

    public boolean isArmed() {
        return armed;
    }
}
