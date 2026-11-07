package glsmspike.loading.cr;

import com.gtnewhorizons.angelica.glsm.GLSMPrograms;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import org.lwjgl.BufferUtils;

/** Name-only LWJGL overload used by HammerLib's active-uniform enumeration. */
public final class CrProgramQueries {
    private CrProgramQueries() {}

    public static String glGetActiveUniform(int program, int index, int maxLength) {
        ByteBuffer name = BufferUtils.createByteBuffer(maxLength);
        IntBuffer values = BufferUtils.createIntBuffer(3);
        IntBuffer length = values.duplicate().limit(1);
        IntBuffer size = values.duplicate().position(1).limit(2);
        IntBuffer type = values.duplicate().position(2);
        GLSMPrograms.glGetActiveUniform(program, index, length, size, type, name);
        return StandardCharsets.UTF_8.decode(name.limit(length.get(0))).toString();
    }
}
