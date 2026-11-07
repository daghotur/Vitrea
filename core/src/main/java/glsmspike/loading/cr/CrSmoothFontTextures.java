package glsmspike.loading.cr;

import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

/** Core-profile storage for the dedicated atlases allocated by SmoothFont's GLUtils. */
public final class CrSmoothFontTextures {
    private CrSmoothFontTextures() {}

    public static void glTexImage2D(int target, int level, int internalFormat, int width, int height,
            int border, int format, int type, ByteBuffer pixels) {
        if (target == GL11.GL_TEXTURE_2D && internalFormat == GL11.GL_ALPHA
                && format == GL11.GL_ALPHA && type == GL11.GL_UNSIGNED_BYTE) {
            GLSMTextures.glTexImage2D(target, level, GL30.GL_R8, width, height, border,
                    GL11.GL_RED, type, pixels);
            // A white glyph mask preserves text tint while alpha carries the coverage.
            GLSMTextures.glTexParameteri(target, GL33.GL_TEXTURE_SWIZZLE_R, GL11.GL_ONE);
            GLSMTextures.glTexParameteri(target, GL33.GL_TEXTURE_SWIZZLE_G, GL11.GL_ONE);
            GLSMTextures.glTexParameteri(target, GL33.GL_TEXTURE_SWIZZLE_B, GL11.GL_ONE);
            GLSMTextures.glTexParameteri(target, GL33.GL_TEXTURE_SWIZZLE_A, GL11.GL_RED);
            return;
        }
        if (target == GL11.GL_TEXTURE_2D && internalFormat == GL12.GL_BGRA
                && format == GL12.GL_BGRA && type == GL11.GL_UNSIGNED_BYTE) {
            internalFormat = GL11.GL_RGBA8;
        }
        GLSMTextures.glTexImage2D(target, level, internalFormat, width, height, border, format, type, pixels);
    }

    public static void glTexSubImage2D(int target, int level, int x, int y, int width, int height,
            int format, int type, ByteBuffer pixels) {
        if (target == GL11.GL_TEXTURE_2D && format == GL11.GL_ALPHA && type == GL11.GL_UNSIGNED_BYTE) {
            format = GL11.GL_RED;
        }
        GLSMTextures.glTexSubImage2D(target, level, x, y, width, height, format, type, pixels);
    }
}
