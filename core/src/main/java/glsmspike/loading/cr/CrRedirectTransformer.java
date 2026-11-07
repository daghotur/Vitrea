package glsmspike.loading.cr;

import com.gtnewhorizons.angelica.glsm.loading.ModRedirector;
import glsmspike.loading.SpikeRedirector;
import java.nio.charset.StandardCharsets;
import java.util.function.Predicate;
import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Редиректор GLSM под Foundation (SPIKE-CLEANROOM.md §6.2, КР-3): то же ядро, что под RFB, место в цепочке
 * задаёт getPriority(). До ядра имена LWJGL 3, которых нет в таблицах GLSM, меняются на имена LWJGL 2 (CR4-05);
 * после ядра вызовы перегрузок GLSM, которых нет, уходят в CrArrayBridge (CR4-02). */
public class CrRedirectTransformer implements IClassTransformer {

    static final String BRIDGE = "glsmspike/loading/cr/CrArrayBridge";

    /** Владелец, имя и дескриптор вызовов, которые редиректор даёт, а в GLSM 2.2.44 их нет (CR4-02). */
    static final String[][] ARRAY_CALLS = {
        {"com/gtnewhorizons/angelica/glsm/GLSMQueries", "glGetIntegeri_v", "(II[I)V"},
        {"com/gtnewhorizons/angelica/glsm/GLSMFramebuffer", "glDrawBuffers", "([I)V"},
    };

    private static final String GL11 = "org/lwjgl/opengl/GL11", GL20 = "org/lwjgl/opengl/GL20",
            ARB = "org/lwjgl/opengl/ARBShaderObjects";
    private static final String FB = "(ILjava/nio/FloatBuffer;)V", IIFB = "(IILjava/nio/FloatBuffer;)V",
            IB = "(ILjava/nio/IntBuffer;)V", MAT = "(IZLjava/nio/FloatBuffer;)V";

    /** Владелец, имя LWJGL 3 и дескриптор вызовов Minecraft от Cleanroom, которых нет в таблицах GLSM 2.2.44, и имя
     * LWJGL 2 из этих таблиц (CR4-05). Дескриптор тот же: редиректор находит вызов по новому имени. */
    static final String[][] LWJGL3_NAMES = {
        {GL11, "glFogfv", FB, "glFog"},
        {GL11, "glLightfv", IIFB, "glLight"},
        {GL11, "glLightModelfv", FB, "glLightModel"},
        {GL11, "glMultMatrixf", "(Ljava/nio/FloatBuffer;)V", "glMultMatrix"},
        {GL11, "glTexEnvfv", IIFB, "glTexEnv"},
        {GL11, "glTexGenfv", IIFB, "glTexGen"},
        {GL20, "glUniform1iv", IB, "glUniform1"},
        {GL20, "glUniform2fv", FB, "glUniform2"},
        {GL20, "glUniform2iv", IB, "glUniform2"},
        {GL20, "glUniform3iv", IB, "glUniform3"},
        {GL20, "glUniform4iv", IB, "glUniform4"},
        {GL20, "glUniformMatrix2fv", MAT, "glUniformMatrix2"},
        {ARB, "glUniform1fvARB", FB, "glUniform1ARB"},
        {ARB, "glUniform2fvARB", FB, "glUniform2ARB"},
        {ARB, "glUniform3fvARB", FB, "glUniform3ARB"},
        {ARB, "glUniform4fvARB", FB, "glUniform4ARB"},
        {ARB, "glUniform1ivARB", IB, "glUniform1ARB"},
        {ARB, "glUniform2ivARB", IB, "glUniform2ARB"},
        {ARB, "glUniform3ivARB", IB, "glUniform3ARB"},
        {ARB, "glUniform4ivARB", IB, "glUniform4ARB"},
        {ARB, "glUniformMatrix2fvARB", MAT, "glUniformMatrix2ARB"},
        {ARB, "glUniformMatrix3fvARB", MAT, "glUniformMatrix3ARB"},
        {ARB, "glUniformMatrix4fvARB", MAT, "glUniformMatrix4ARB"},
    };

    /** Promoted extension entrypoints observed in DJ2; owner/name change, descriptor remains exact. */
    static final String[][] PROMOTED_GL_ALIASES = {
        {"org/lwjgl/opengl/ARBVertexShader", "glVertexAttrib4fARB", "(IFFFF)V", GL20, "glVertexAttrib4f"},
        {"org/lwjgl/opengl/EXTFramebufferBlit", "glBlitFramebufferEXT", "(IIIIIIIIII)V",
                "org/lwjgl/opengl/GL30", "glBlitFramebuffer"},
    };

    private final ModRedirector redirector = SpikeRedirector.create();
    private final String[] exclusions = redirector.getTransformerExclusions();

    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        final byte[] in = isExcluded(transformedName) ? basicClass : toLwjgl2Names(basicClass);
        final byte[] redirected = toProgramQueryBridge(toArrayBridge(redirector.transform(transformedName, in, this)));
        if (redirected == null || !"bre.smoothfont.util.GLUtils".equals(transformedName)) return redirected;
        return rewrite(redirected, call -> {
            if (!call.owner.equals("com/gtnewhorizons/angelica/glsm/GLSMTextures")
                    || !call.desc.equals("(IIIIIIIILjava/nio/ByteBuffer;)V")
                    || !call.name.equals("glTexImage2D") && !call.name.equals("glTexSubImage2D")) return false;
            call.owner = "glsmspike/loading/cr/CrSmoothFontTextures";
            return true;
        });
    }

    /** Перекрывает default-метод IClassTransformer из Foundation; в API LaunchWrapper его нет, поэтому без
     * @Override. Значение выбирается по печати отладчика Foundation в CR2 и задаётся без пересборки. */
    public int getPriority() {
        return Integer.getInteger("glsmspike.redirectorPriority", 1000);
    }

    /** Меняет у вызовов из LWJGL3_NAMES только имя. Классы, исключённые редиректором, сюда не идут: в адаптерах
     * LWJGLY метод с именем LWJGL 2 сам зовёт имя LWJGL 3, и замена дала бы рекурсию. */
    static byte[] toLwjgl2Names(byte[] bytes) {
        if (bytes == null || !mentions(bytes, "org/lwjgl/opengl/")) {
            return bytes;
        }
        return rewrite(bytes, call -> {
            final String[] alias = find(PROMOTED_GL_ALIASES, call);
            if (alias != null) {
                call.owner = alias[3];
                call.name = alias[4];
                return true;
            }
            final String[] row = find(LWJGL3_NAMES, call);
            if (row != null) {
                call.name = row[3];
            }
            return row != null;
        });
    }

    /** Меняет у вызовов из ARRAY_CALLS только владельца; классы без этих имён не разбираются. */
    static byte[] toArrayBridge(byte[] bytes) {
        if (bytes == null || !mentions(bytes, "glGetIntegeri_v") && !mentions(bytes, "glDrawBuffers")) {
            return bytes;
        }
        return rewrite(bytes, call -> {
            final boolean hit = find(ARRAY_CALLS, call) != null;
            if (hit) {
                call.owner = BRIDGE;
            }
            return hit;
        });
    }

    private static byte[] toProgramQueryBridge(byte[] bytes) {
        if (bytes == null || !mentions(bytes, "glGetActiveUniform")) return bytes;
        return rewrite(bytes, call -> {
            if (!call.owner.equals("com/gtnewhorizons/angelica/glsm/GLSMPrograms")
                    || !call.name.equals("glGetActiveUniform") || !call.desc.equals("(III)Ljava/lang/String;")) return false;
            call.owner = "glsmspike/loading/cr/CrProgramQueries";
            return true;
        });
    }

    /** Отдаёт edit каждый INVOKESTATIC; класс пересобирается, только если edit хоть один вызов поменял. */
    private static byte[] rewrite(byte[] bytes, Predicate<MethodInsnNode> edit) {
        ClassNode cn = new ClassNode();
        new ClassReader(bytes).accept(cn, 0);
        int rewritten = 0;
        for (MethodNode mn : cn.methods) {
            for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn.getOpcode() == Opcodes.INVOKESTATIC && edit.test((MethodInsnNode) insn)) {
                    rewritten++;
                }
            }
        }
        if (rewritten == 0) {
            return bytes;
        }
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return cw.toByteArray();
    }

    private static String[] find(String[][] table, MethodInsnNode call) {
        for (String[] c : table) {
            if (c[0].equals(call.owner) && c[1].equals(call.name) && c[2].equals(call.desc)) {
                return c;
            }
        }
        return null;
    }

    private boolean isExcluded(String transformedName) {
        for (String prefix : exclusions) {
            if (transformedName.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean mentions(byte[] bytes, String s) {
        final byte[] p = s.getBytes(StandardCharsets.US_ASCII);
        outer:
        for (int i = 0; i + p.length <= bytes.length; i++) {
            for (int j = 0; j < p.length; j++) {
                if (bytes[i + j] != p[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }
}
