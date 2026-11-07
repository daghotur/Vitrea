package iriscr.platform;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnewhorizons.angelica.glsm.backend.BackendManager;
import com.gtnewhorizons.angelica.iris.IrisGLSMBridge;
import iriscr.config.IrisSettings;
import net.coderbot.iris.Iris;
import net.minecraft.client.Minecraft;
import net.minecraftforge.common.MinecraftForge;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Orders the port's lifecycle checkpoints without initializing GL from a coremod. */
public final class IrisBootstrap {
    private static final Logger LOGGER = LogManager.getLogger("iriscr");
    private static boolean early;
    private static boolean glReady;
    private static boolean modReady;
    private static boolean loadingComplete;

    public static void early() {
        if (!IrisSettings.enableIris || early) return;
        Iris.INSTANCE.onEarlyInitialize();
        early = true;
        LOGGER.info("Checkpoint early: config initialized, no OpenGL access");
    }

    public static void afterGl() {
        if (!IrisSettings.enableIris || glReady) return;
        if (!early) throw new IllegalStateException("Iris GL checkpoint preceded its early initialization");
        if (GLStateManager.getMainThread() != Thread.currentThread()) {
            throw new IllegalStateException("Iris must initialize on the GLSM render thread");
        }
        Iris.onRenderSystemInit();
        glReady = true;
        LOGGER.info("Checkpoint GL ready: backend={}", BackendManager.RENDER_BACKEND.getName());
    }

    public static void modInit() {
        if (!IrisSettings.enableIris || modReady) return;
        if (!glReady) throw new IllegalStateException("Iris FML init preceded the GL checkpoint");
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getResourceManager() == null || mc.getTextureManager() == null) {
            throw new IllegalStateException("Iris resource managers are not ready");
        }
        IrisGLSMBridge.installImmediateExtendedHandler();
        IrisGLSMBridge.register();
        Iris.INSTANCE.fmlInitEvent();
        MinecraftForge.EVENT_BUS.register(Iris.INSTANCE);
        IrisExtrasControls.register();
        modReady = true;
        LOGGER.info("Checkpoint resources ready: GLSM bridge and event handlers registered once");
    }

    public static void loadingComplete() {
        if (!IrisSettings.enableIris || loadingComplete) return;
        if (!modReady) throw new IllegalStateException("Iris title screen preceded FML/resource initialization");
        Iris.onLoadingComplete();
        loadingComplete = true;
        LOGGER.info("Checkpoint loading complete: shaderpack enabled={}, selected={}",
            Iris.getIrisConfig().areShadersEnabled(), Iris.getIrisConfig().getShaderPackName().orElse("none"));
        if (Boolean.getBoolean("iriscr.checkGl")) iriscr.checks.IrisGlChecks.run();
        iriscr.checks.TerrainWorldChecks.start();
        iriscr.checks.WorldRegressionChecks.start();
        iriscr.checks.RealPackWorldChecks.start();
    }
    private IrisBootstrap() {}
}
