package iriscr.platform;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/** Emits the Iris list gradients through the Minecraft 1.12.2 vertex format. */
public final class GuiDraw {
    private static int color = 0xffffff;
    private static int alpha = 255;

    public static void begin() {
        color = 0xffffff;
        alpha = 255;
        Tessellator.getInstance().getBuffer().begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
    }

    public static void color(int rgb, int opacity) {
        color = rgb;
        alpha = opacity;
    }

    public static void vertex(double x, double y, double z, double u, double v) {
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        buffer.pos(x, y, z).tex(u, v).color((color >> 16) & 255, (color >> 8) & 255, color & 255, alpha).endVertex();
    }

    public static void draw() { Tessellator.getInstance().draw(); }
    private GuiDraw() {}
}
