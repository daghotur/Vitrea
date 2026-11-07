package iriscr.checks;

import static iriscr.checks.IrisGlChecks.require;

import com.gtnewhorizons.angelica.glsm.GLSMAttribStack;
import com.gtnewhorizons.angelica.glsm.GLSMBlend;
import com.gtnewhorizons.angelica.glsm.StateSet;
import com.gtnewhorizons.angelica.glsm.backend.BackendManager;
import com.gtnewhorizons.angelica.glsm.states.BlendState;
import java.lang.reflect.Method;
import net.coderbot.iris.gl.blending.BlendModeStorage;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/** Exercises the native profile and both overload families through the real GLSM blend boundary. */
public final class NativeBlendProfileChecks {
    public static void run() throws Exception {
        require(!BlendModeStorage.isOverrideHeld(), "blend check started inside an existing override");
        final int[] previousDriver = driverState();
        final boolean previousEnabled = GLSMBlend.isEffectiveBlendEnabled();
        final BlendState previous = GLSMBlend.getEffectiveBlendState(new BlendState());
        final int depth = GLSMAttribStack.pushState(StateSet.BLEND);
        try {
            // Warm the native profile cache, then deliberately diverge the shared GLSM state.
            GlStateManager.Profile.PLAYER_SKIN.apply();
            GLSMBlend.disableBlend();
            GLSMBlend.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO);
            GlStateManager.Profile.PLAYER_SKIN.apply();
            expect(true, GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO,
                "native player profile after divergent GLSM state");
            GlStateManager.Profile.PLAYER_SKIN.clean();
            GLSMBlend.enableBlend();
            GlStateManager.Profile.PLAYER_SKIN.clean();
            require(!GLSMBlend.isEffectiveBlendEnabled(), "native player profile clean skipped after GLSM change");
            expectDriverEnabled(false, "native player profile clean");

            final Method two = method("blendFunc", "func_179112_b", int.class, int.class);
            final Method four = method("tryBlendFuncSeparate", "func_179120_a", int.class, int.class, int.class, int.class);
            final Method twoEnum = method("blendFunc", "func_187401_a", GlStateManager.SourceFactor.class, GlStateManager.DestFactor.class);
            final Method fourEnum = method("tryBlendFuncSeparate", "func_187428_a", GlStateManager.SourceFactor.class,
                GlStateManager.DestFactor.class, GlStateManager.SourceFactor.class, GlStateManager.DestFactor.class);
            // Reflection prevents the call-site redirector from bypassing the native methods under test.
            two.invoke(null, GL11.GL_ONE, GL11.GL_ZERO);
            GLSMBlend.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            two.invoke(null, GL11.GL_ONE, GL11.GL_ZERO);
            expectFactors(GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE, GL11.GL_ZERO, "native integer blendFunc");

            four.invoke(null, GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
            GLSMBlend.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO);
            four.invoke(null, GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
            expectFactors(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, "native integer separate blend");

            twoEnum.invoke(null, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            GLSMBlend.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            twoEnum.invoke(null, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            expectFactors(GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE, GL11.GL_ZERO, "native enum blendFunc");
            fourEnum.invoke(null, GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            GLSMBlend.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO);
            fourEnum.invoke(null, GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            expectFactors(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, "native enum separate blend");

            GLSMBlend.disableBlend();
            BlendModeStorage.overrideBlend(new BlendState(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO));
            GlStateManager.Profile.PLAYER_SKIN.apply();
            require(BlendModeStorage.isOverrideHeld() && BlendModeStorage.isBlendLocked(), "native profile released Iris blend override");
            expectDriver(true, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, "Iris override during native profile");
            expect(true, GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO,
                "deferred native player blend", false);
            BlendModeStorage.restoreBlend();
            expect(true, GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO,
                "native player blend after override release");
            BlendModeStorage.overrideBlend(null);
            GlStateManager.Profile.PLAYER_SKIN.apply();
            require(BlendModeStorage.isOverrideHeld() && BlendModeStorage.isBlendLocked(), "native profile released disabled blend override");
            expectDriverEnabled(false, "disabled Iris override during native profile");
            BlendModeStorage.restoreBlend();
            expect(true, GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO,
                "native player blend after disabled override release");
        } finally {
            if (BlendModeStorage.isOverrideHeld()) BlendModeStorage.restoreBlend();
            GLSMAttribStack.popStateTo(depth);
        }
        final BlendState restored = GLSMBlend.getEffectiveBlendState(new BlendState());
        require(GLSMBlend.isEffectiveBlendEnabled() == previousEnabled && equalFactors(restored, previous), "native blend check did not restore GLSM state");
        if (previousDriver != null) require(java.util.Arrays.equals(previousDriver, driverState()), "native blend check did not restore driver state");
    }

    private static Method method(String deobfuscated, String srg, Class<?>... parameters) throws NoSuchMethodException {
        try { return GlStateManager.class.getDeclaredMethod(srg, parameters); }
        catch (NoSuchMethodException ignored) { return GlStateManager.class.getDeclaredMethod(deobfuscated, parameters); }
    }

    private static void expect(boolean enabled, int sr, int dr, int sa, int da, String label) {
        expect(enabled, sr, dr, sa, da, label, true);
    }

    private static void expect(boolean enabled, int sr, int dr, int sa, int da, String label, boolean checkDriver) {
        require(GLSMBlend.isEffectiveBlendEnabled() == enabled, label + " effective enable");
        final BlendState state = GLSMBlend.getEffectiveBlendState(new BlendState());
        require(state.getSrcRgb() == sr && state.getDstRgb() == dr && state.getSrcAlpha() == sa && state.getDstAlpha() == da,
            label + " effective factors " + state.getSrcRgb() + "," + state.getDstRgb() + "," + state.getSrcAlpha() + "," + state.getDstAlpha());
        if (checkDriver) expectDriver(enabled, sr, dr, sa, da, label);
    }

    private static void expectFactors(int sr, int dr, int sa, int da, String label) {
        expect(GLSMBlend.isEffectiveBlendEnabled(), sr, dr, sa, da, label);
    }

    private static boolean equalFactors(BlendState a, BlendState b) {
        return a.getSrcRgb() == b.getSrcRgb() && a.getDstRgb() == b.getDstRgb()
            && a.getSrcAlpha() == b.getSrcAlpha() && a.getDstAlpha() == b.getDstAlpha();
    }

    private static int[] driverState() {
        if (BackendManager.RENDER_BACKEND.isSDLGPU()) return null;
        final var backend = BackendManager.RENDER_BACKEND;
        return new int[]{backend.getInteger(GL11.GL_BLEND), backend.getInteger(GL14.GL_BLEND_SRC_RGB),
            backend.getInteger(GL14.GL_BLEND_DST_RGB), backend.getInteger(GL14.GL_BLEND_SRC_ALPHA), backend.getInteger(GL14.GL_BLEND_DST_ALPHA)};
    }

    private static void expectDriverEnabled(boolean enabled, String label) {
        final int[] actual = driverState();
        if (actual != null) require(actual[0] == (enabled ? 1 : 0), label + " driver enable=" + actual[0]);
    }

    private static void expectDriver(boolean enabled, int sr, int dr, int sa, int da, String label) {
        final int[] actual = driverState();
        if (actual != null) require(java.util.Arrays.equals(actual, new int[]{enabled ? 1 : 0, sr, dr, sa, da}),
            label + " driver state=" + java.util.Arrays.toString(actual));
    }

    private NativeBlendProfileChecks() {}
}
