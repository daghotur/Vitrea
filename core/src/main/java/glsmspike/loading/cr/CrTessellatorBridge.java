package glsmspike.loading.cr;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * Мост Tessellator под Foundation (SPIKE-CLEANROOM.md §6.2, КР-9; LOG.md, CR4-03): логика TessellatorCtorBridge из
 * spike-mod без изменений, другая только обёртка — байты вместо ClassNodeHandle RFB. GTNHLib DirectTessellator
 * extends Tessellator и пользуется API 1.7.10 (R3-03): no-arg ctor (буфер 1 МиБ, как в 1.7.10), 19 слотов состояния,
 * статические byteBuffer (заглушка glsm, R4-02) и instance, reset() и setNormal(FFF). GL-вызовов не добавляет.
 * Хвост <clinit> встаёт перед его последним RETURN.
 */
public class CrTessellatorBridge implements IClassTransformer {

    static final String TARGET = "net.minecraft.client.renderer.Tessellator";

    static final String[][] SLOTS = {
        {"brightness", "I"}, {"color", "I"}, {"drawMode", "I"}, {"hasBrightness", "Z"}, {"hasColor", "Z"},
        {"hasNormals", "Z"}, {"hasTexture", "Z"}, {"isColorDisabled", "Z"}, {"isDrawing", "Z"}, {"normal", "I"},
        {"rawBuffer", "[I"}, {"rawBufferIndex", "I"}, {"rawBufferSize", "I"}, {"textureU", "D"}, {"textureV", "D"},
        {"vertexCount", "I"}, {"xOffset", "D"}, {"yOffset", "D"}, {"zOffset", "D"},
    };

    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        if (basicClass == null || !TARGET.equals(transformedName)) {
            return basicClass;
        }
        ClassNode cn = new ClassNode();
        new ClassReader(basicClass).accept(cn, 0);
        bridge(cn);
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return cw.toByteArray();
    }

    static void bridge(ClassNode cn) {
        if (!hasMethod(cn, "<init>", "()V")) {
            MethodNode ctor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
            ctor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            ctor.instructions.add(new LdcInsnNode(0x100000));
            ctor.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, cn.name, "<init>", "(I)V", false));
            ctor.instructions.add(new InsnNode(Opcodes.RETURN));
            cn.methods.add(ctor);
        }
        for (String[] slot : SLOTS) {
            if (!hasField(cn, slot[0], slot[1])) {
                cn.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, slot[0], slot[1], null, null));
            }
        }
        // public static ByteBuffer byteBuffer — общий нативный буфер 1.7.10:
        // ByteBuffer.allocateDirect(0x200000 * 4).order(nativeOrder()), его делят DirectTessellator и CallbackTessellator
        if (!hasField(cn, "byteBuffer", "Ljava/nio/ByteBuffer;")) {
            cn.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "byteBuffer", "Ljava/nio/ByteBuffer;",
                    null, null));
            InsnList head = new InsnList();
            head.add(new LdcInsnNode(0x200000 * 4));
            head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/nio/ByteBuffer", "allocateDirect",
                    "(I)Ljava/nio/ByteBuffer;", false));
            head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/nio/ByteOrder", "nativeOrder",
                    "()Ljava/nio/ByteOrder;", false));
            head.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/nio/ByteBuffer", "order",
                    "(Ljava/nio/ByteOrder;)Ljava/nio/ByteBuffer;", false));
            head.add(new FieldInsnNode(Opcodes.PUTSTATIC, cn.name, "byteBuffer", "Ljava/nio/ByteBuffer;"));
            clinit(cn).instructions.insert(head);
        }
        // public static Tessellator instance — синглтон 1.7.10: отдельный экземпляр 1 МиБ через мост-ctor,
        // ванильный INSTANCE (SRG-имя) не трогаем
        if (!hasField(cn, "instance", "L" + cn.name + ";")) {
            cn.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "instance", "L" + cn.name + ";",
                    null, null));
            InsnList tail = new InsnList();
            tail.add(new TypeInsnNode(Opcodes.NEW, cn.name));
            tail.add(new InsnNode(Opcodes.DUP));
            tail.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, cn.name, "<init>", "()V", false));
            tail.add(new FieldInsnNode(Opcodes.PUTSTATIC, cn.name, "instance", "L" + cn.name + ";"));
            MethodNode clinit = clinit(cn);
            AbstractInsnNode ret = lastReturn(clinit);
            if (ret != null) {
                clinit.instructions.insertBefore(ret, tail);
            } else {
                clinit.instructions.add(tail);
                clinit.instructions.add(new InsnNode(Opcodes.RETURN));
            }
        }
        // reset() как в 1.7.10: xOffset = yOffset = zOffset = 0.0
        if (!hasMethod(cn, "reset", "()V")) {
            MethodNode reset = new MethodNode(Opcodes.ACC_PUBLIC, "reset", "()V", null, null);
            for (String off : new String[] {"xOffset", "yOffset", "zOffset"}) {
                reset.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
                reset.instructions.add(new LdcInsnNode(0.0));
                reset.instructions.add(new FieldInsnNode(Opcodes.PUTFIELD, cn.name, off, "D"));
            }
            reset.instructions.add(new InsnNode(Opcodes.RETURN));
            cn.methods.add(reset);
        }
        // setNormal(FFF) как в 1.7.10: hasNormals = true (поля normalX/Y/Z вне использованной поверхности)
        if (!hasMethod(cn, "setNormal", "(FFF)V")) {
            MethodNode sn = new MethodNode(Opcodes.ACC_PUBLIC, "setNormal", "(FFF)V", null, null);
            sn.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
            sn.instructions.add(new InsnNode(Opcodes.ICONST_1));
            sn.instructions.add(new FieldInsnNode(Opcodes.PUTFIELD, cn.name, "hasNormals", "Z"));
            sn.instructions.add(new InsnNode(Opcodes.RETURN));
            cn.methods.add(sn);
        }
    }

    static MethodNode clinit(ClassNode cn) {
        for (MethodNode m : cn.methods) {
            if ("<clinit>".equals(m.name)) {
                return m;
            }
        }
        MethodNode clinit = new MethodNode(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.instructions.add(new InsnNode(Opcodes.RETURN));
        cn.methods.add(clinit);
        return clinit;
    }

    static AbstractInsnNode lastReturn(MethodNode m) {
        for (AbstractInsnNode insn = m.instructions.getLast(); insn != null; insn = insn.getPrevious()) {
            if (insn.getOpcode() == Opcodes.RETURN) {
                return insn;
            }
        }
        return null;
    }

    static boolean hasMethod(ClassNode cn, String name, String desc) {
        for (MethodNode m : cn.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return true;
            }
        }
        return false;
    }

    static boolean hasField(ClassNode cn, String name, String desc) {
        for (FieldNode f : cn.fields) {
            if (name.equals(f.name) && desc.equals(f.desc)) {
                return true;
            }
        }
        return false;
    }
}
