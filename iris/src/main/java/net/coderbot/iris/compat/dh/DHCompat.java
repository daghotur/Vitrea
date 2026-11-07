package net.coderbot.iris.compat.dh;

import com.gtnewhorizons.angelica.rendering.RenderingState;
import net.coderbot.iris.pipeline.DeferredWorldRenderingPipeline;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4fc;

/** OpenGL-only build: no Distant Horizons integration or exported DH objects. */
public final class DHCompat {
    public DHCompat(DeferredWorldRenderingPipeline pipeline, boolean renderDHShadow) {}
    public static void run() {
        try {
            Class.forName("com.seibel.distanthorizons.DistantHorizonsTweaker", false, DHCompat.class.getClassLoader());
        } catch (ClassNotFoundException absent) { return; }
        throw new UnsupportedOperationException("This Iris 1.12.2 build does not support Distant Horizons");
    }
    public static Matrix4fc getProjection() { return RenderingState.INSTANCE.getProjectionMatrix(); }
    public static boolean lastPackIncompatible() { return false; }
    public static boolean isPresent() { return false; }
    public static float getFarPlane() { return 0.01f; }
    public static float getNearPlane() { return 0.01f; }
    public static int getRenderDistance() { return Minecraft.getMinecraft().gameSettings.renderDistanceChunks * 16; }
    public static boolean checkFrame() { return false; }
    public static boolean hasRenderingEnabled() { return false; }
    public void clearPipeline() {}
    public int getDepthTex() { return -1; }
    public int getDepthTexNoTranslucent() { return -1; }
}
