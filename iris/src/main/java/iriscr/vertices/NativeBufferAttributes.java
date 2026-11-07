package iriscr.vertices;

import com.gtnewhorizons.angelica.glsm.GLSMAttribStack;
import com.gtnewhorizons.angelica.glsm.GLSMBuffers;
import com.gtnewhorizons.angelica.glsm.GLSMVertexInput;
import com.gtnewhorizons.angelica.glsm.hooks.GLSMHooks;
import com.gtnewhorizons.angelica.glsm.hooks.ImmediateExtendedAttribHandler;
import com.gtnewhorizons.angelica.iris.ImmediateExtendedAttribs;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import net.coderbot.iris.vertices.IrisQuadView;
import net.coderbot.iris.vertices.NormI8;
import net.coderbot.iris.vertices.NormalHelper;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

/**
 * Supplies Iris attributes on the native client-array uploader path. The original vertex bytes/format stay intact;
 * GLSM uploads these additional client pointers with the ordinary arrays, and its client stack restores them.
 */
public final class NativeBufferAttributes {
    private static final int CANONICAL_STRIDE = 24;
    private static final int EXT_STRIDE = 28;
    private static ByteBuffer canonical = direct(4096);
    private static ByteBuffer extra = direct(4096);
    private static final View view = new View();
    private static final Vector3f faceNormal = new Vector3f();

    public static boolean begin(BufferBuilder buffer) {
        final ImmediateExtendedAttribHandler handler = GLSMHooks.immediateExtendedHandler;
        if (handler == null || buffer.getVertexCount() == 0) return false;
        final boolean extended = handler.wantsExtended();
        final boolean ids = handler.wantsEntityIds();
        final boolean material = ImmediateExtendedAttribs.wantsNativeMaterial();
        final boolean normal = ImmediateExtendedAttribs.wantsNativeNormal();
        if (!extended && !ids && !material && !normal) return false;
        final VertexFormat format = buffer.getVertexFormat();
        final int positionElement = element(format, VertexFormatElement.EnumUsage.POSITION, 0);
        if (positionElement < 0) return false;
        final int uvElement = element(format, VertexFormatElement.EnumUsage.UV, 0);
        final int normalElement = element(format, VertexFormatElement.EnumUsage.NORMAL, 0);
        final int count = buffer.getVertexCount();
        final int primitive = ImmediateExtendedAttribHandler.extPrimVerts(buffer.getDrawMode(), count);
        final NativeVertexData attribution = ((NativeBufferContext) buffer).iriscr$vertexData();
        attribution.capture(count);
        canonical = ensure(canonical, count * CANONICAL_STRIDE);
        extra = ensure(extra, count * EXT_STRIDE);
        final ByteBuffer source = buffer.getByteBuffer().duplicate().order(ByteOrder.nativeOrder());
        final int stride = format.getSize();
        for (int v = 0; v < count; v++) {
            final int at = v * CANONICAL_STRIDE;
            for (int c = 0; c < 3; c++) canonical.putFloat(at + c * 4, component(source, v * stride, format, positionElement, c, false));
            canonical.putFloat(at + 12, uvElement >= 0 ? component(source, v * stride, format, uvElement, 0, false) : 0);
            canonical.putFloat(at + 16, uvElement >= 0 ? component(source, v * stride, format, uvElement, 1, false) : 0);
            final int packedNormal = normalElement >= 0 ? NormI8.pack(
                component(source, v * stride, format, normalElement, 0, true),
                component(source, v * stride, format, normalElement, 1, true),
                component(source, v * stride, format, normalElement, 2, true), 0) : 0;
            canonical.putInt(at + 20, packedNormal);
            extra.putInt(v * EXT_STRIDE, packedNormal);
            final long info = attribution.entityIds(v);
            extra.putShort(v * EXT_STRIDE + 16, (short) info);
            extra.putShort(v * EXT_STRIDE + 18, (short) (info >>> 16));
            extra.putShort(v * EXT_STRIDE + 20, (short) (info >>> 32));
            extra.putShort(v * EXT_STRIDE + 22, (short) 0);
            extra.putShort(v * EXT_STRIDE + 24, (short) attribution.materialId(v));
            extra.putShort(v * EXT_STRIDE + 26, (short) 0);
        }
        if (normalElement < 0 && primitive != 0) {
            for (int v = 0; v < count; v += primitive) {
                view.base = v * CANONICAL_STRIDE;
                if (primitive == 4) NormalHelper.computeFaceNormal(faceNormal, view);
                else NormalHelper.computeFaceNormalTri(faceNormal, view);
                final int packed = NormI8.pack(faceNormal.x, faceNormal.y, faceNormal.z, 0);
                for (int i = 0; i < primitive; i++) extra.putInt((v + i) * EXT_STRIDE, packed);
            }
        }
        final boolean buildExtended = extended && uvElement >= 0 && primitive != 0;
        if (buildExtended) {
            handler.buildPacked(com.gtnewhorizon.gtnhlib.bytebuf.MemoryUtilities.memAddress(canonical), CANONICAL_STRIDE, 0, 12,
                normalElement >= 0 ? 20 : -1, count, primitive, com.gtnewhorizon.gtnhlib.bytebuf.MemoryUtilities.memAddress(extra) + 4, EXT_STRIDE);
        }
        GLSMAttribStack.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        try {
            GLSMBuffers.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            if (normal && normalElement < 0 && primitive != 0) pointer(4, 3, GL11.GL_BYTE, true, 0);
            if (buildExtended) {
                pointer(ImmediateExtendedAttribHandler.LOC_MID_TEX, 2, GL11.GL_FLOAT, false, 4);
                pointer(ImmediateExtendedAttribHandler.LOC_TANGENT, 4, GL11.GL_BYTE, true, 12);
            }
            if (ids) pointer(ImmediateExtendedAttribHandler.LOC_ENTITY_IDS, 4, GL11.GL_UNSIGNED_SHORT, true, 16);
            if (material) pointer(ImmediateExtendedAttribHandler.LOC_MC_ENTITY, 2, GL11.GL_SHORT, false, 24);
            return true;
        } catch (Throwable failure) {
            end();
            throw failure;
        }
    }

    public static void end() { GLSMAttribStack.glPopClientAttrib(); }

    private static void pointer(int location, int size, int type, boolean normalized, int offset) {
        final ByteBuffer bytes = extra.duplicate().order(ByteOrder.nativeOrder());
        bytes.position(offset);
        GLSMVertexInput.glEnableVertexAttribArray(location);
        GLSMVertexInput.glVertexAttribPointer(location, size, type, normalized, EXT_STRIDE, bytes);
        GLSMVertexInput.glVertexAttribDivisor(location, 0);
    }

    private static int element(VertexFormat format, VertexFormatElement.EnumUsage usage, int index) {
        for (int e = 0; e < format.getElementCount(); e++) {
            final VertexFormatElement element = format.getElement(e);
            if (element.getUsage() == usage && element.getIndex() == index) return e;
        }
        return -1;
    }

    private static float component(ByteBuffer bytes, int vertex, VertexFormat format, int index, int component, boolean normalized) {
        final VertexFormatElement element = format.getElement(index);
        if (component >= element.getElementCount()) return 0;
        final VertexFormatElement.EnumType type = element.getType();
        final int at = vertex + format.getOffset(index) + component * type.getSize();
        return switch (type) {
            case FLOAT -> bytes.getFloat(at);
            case BYTE -> normalized ? Math.max(-1f, bytes.get(at) / 127f) : bytes.get(at);
            case UBYTE -> normalized ? (bytes.get(at) & 255) / 255f : bytes.get(at) & 255;
            case SHORT -> normalized ? Math.max(-1f, bytes.getShort(at) / 32767f) : bytes.getShort(at);
            case USHORT -> normalized ? (bytes.getShort(at) & 65535) / 65535f : bytes.getShort(at) & 65535;
            case INT -> normalized ? Math.max(-1f, bytes.getInt(at) / 2147483647f) : bytes.getInt(at);
            case UINT -> normalized ? Integer.toUnsignedLong(bytes.getInt(at)) / 4294967295f : Integer.toUnsignedLong(bytes.getInt(at));
        };
    }

    private static ByteBuffer ensure(ByteBuffer buffer, int bytes) {
        if (buffer.capacity() < bytes) buffer = direct(Math.max(bytes, buffer.capacity() * 2));
        buffer.clear();
        buffer.limit(bytes);
        return buffer;
    }

    private static ByteBuffer direct(int bytes) { return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder()); }

    private static final class View implements IrisQuadView {
        private int base;
        @Override public float x(int i) { return canonical.getFloat(base + i * CANONICAL_STRIDE); }
        @Override public float y(int i) { return canonical.getFloat(base + i * CANONICAL_STRIDE + 4); }
        @Override public float z(int i) { return canonical.getFloat(base + i * CANONICAL_STRIDE + 8); }
        @Override public float u(int i) { return canonical.getFloat(base + i * CANONICAL_STRIDE + 12); }
        @Override public float v(int i) { return canonical.getFloat(base + i * CANONICAL_STRIDE + 16); }
    }

    private NativeBufferAttributes() {}
}
