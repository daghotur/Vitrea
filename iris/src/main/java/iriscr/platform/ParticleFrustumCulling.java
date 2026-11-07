package iriscr.platform;

import net.minecraft.entity.Entity;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;

/** Camera and counters for the ordinary particle batches in the current world frame. */
public final class ParticleFrustumCulling {
    private static View passView;
    private static View drawingView;
    private static int checked;
    private static int culled;

    private record View(Viewport viewport, Entity entity) {}

    public static void beginFrame() {
        checked = 0;
        culled = 0;
        clearView();
    }

    public static void clearView() {
        passView = null;
    }

    public static void setView(Viewport viewport, Entity entity) {
        passView = new View(viewport, entity);
    }

    public static void draw(Runnable drawParticles) {
        View previous = drawingView;
        drawingView = passView;
        try {
            drawParticles.run();
        } finally {
            drawingView = previous;
        }
    }

    public static Viewport getViewport(Entity entity) {
        View view = drawingView;
        return entity != null && view != null && view.entity() == entity ? view.viewport() : null;
    }

    public static boolean shouldCull(Viewport viewport, double minX, double minY, double minZ,
                                    double maxX, double maxY, double maxZ) {
        if (!Double.isFinite(minX) || !Double.isFinite(minY) || !Double.isFinite(minZ)
            || !Double.isFinite(maxX) || !Double.isFinite(maxY) || !Double.isFinite(maxZ)) {
            return false;
        }

        checked++;
        if (viewport.isBoxVisible(minX, minY, minZ, maxX, maxY, maxZ)) return false;
        culled++;
        return true;
    }

    public static int getChecked() { return checked; }
    public static int getCulled() { return culled; }

    private ParticleFrustumCulling() {}
}
