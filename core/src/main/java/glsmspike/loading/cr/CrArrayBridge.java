package glsmspike.loading.cr;

import com.gtnewhorizons.angelica.glsm.GLSMFramebuffer;
import com.gtnewhorizons.angelica.glsm.GLSMQueries;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

/**
 * Перегрузки с int[], которых нет в GLSM 2.2.44 (LOG.md, CR4-02): Kirino зовёт glGetIntegeri_v(int, int, int[]),
 * Celeritas (LWJGL3Service) — glDrawBuffers(int[]). Редиректор GLSM переводит их на GLSM по имени с тем же
 * дескриптором, CrRedirectTransformer — дальше сюда. Массив копируется в прямой буфер, зовётся вариант GLSM с IntBuffer.
 */
public final class CrArrayBridge {

    private CrArrayBridge() {}

    public static void glGetIntegeri_v(int target, int index, int[] data) {
        final IntBuffer buf = direct(data.length);
        GLSMQueries.glGetIntegeri_v(target, index, buf);
        buf.get(0, data);
    }

    public static void glDrawBuffers(int[] bufs) {
        final IntBuffer buf = direct(bufs.length);
        buf.put(0, bufs);
        GLSMFramebuffer.glDrawBuffers(buf);
    }

    private static IntBuffer direct(int n) {
        return ByteBuffer.allocateDirect(n * Integer.BYTES).order(ByteOrder.nativeOrder()).asIntBuffer();
    }
}
