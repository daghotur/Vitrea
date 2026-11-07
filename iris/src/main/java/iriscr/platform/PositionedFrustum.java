package iriscr.platform;

/** Keeps the camera origin available to the Celeritas viewport adapter on Minecraft 1.12.2. */
public class PositionedFrustum extends net.minecraft.client.renderer.culling.Frustum {
    protected double xPosition;
    protected double yPosition;
    protected double zPosition;

    @Override
    public void setPosition(double x, double y, double z) {
        super.setPosition(x, y, z);
        xPosition = x;
        yPosition = y;
        zPosition = z;
    }
}
