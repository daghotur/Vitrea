package iriscr.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.apache.logging.log4j.LogManager;

/** Settings consumed by the OpenGL port; shader-pack enablement belongs to IrisConfig. */
public final class IrisSettings {
    private static boolean loaded;
    public static boolean enableIris = true;
    public static boolean enableHardcodedCustomUniforms = true;
    public static boolean useTotalWorldTime;
    public static boolean useVanillaChunkTracking = true;
    public static boolean shaderParityFlip;
    public static boolean defineIsIris = true;
    public static boolean enablePBRDebug;
    public static int anisotropy = 1;
    public static float shadowGraphAngleDelta = 0.1f;
    public static float shadowGraphHorizonScale = 1.0f;
    public static boolean cullShadowTileEntities;
    public static int shadowTileEntityMaxDistance = 128;
    public static boolean shadowSkipInMeshTileEntities;
    public static boolean entityShadowReplayEnabled() { return false; }
    public static boolean cubeInstancingEnabled() { return false; }

    public static synchronized void load(Path gameDirectory) {
        if (loaded) return;
        Path file = gameDirectory.resolve("config/iris-cr.properties");
        Properties properties = new Properties();
        try {
            if (Files.isRegularFile(file)) {
                try (InputStream in = Files.newInputStream(file)) { properties.load(in); }
            }
            enableIris = booleanValue(properties, "enableIris", true);
            enableHardcodedCustomUniforms = booleanValue(properties, "hardcodedCustomUniforms", true);
            useTotalWorldTime = booleanValue(properties, "useTotalWorldTime", false);
            shaderParityFlip = booleanValue(properties, "shaderParityFlip", false);
            defineIsIris = booleanValue(properties, "defineIsIris", true);
            anisotropy = integerValue(properties, "anisotropy", 1, 1, 16);
            if (!Files.exists(file)) {
                properties.setProperty("enableIris", Boolean.toString(enableIris));
                properties.setProperty("hardcodedCustomUniforms", Boolean.toString(enableHardcodedCustomUniforms));
                properties.setProperty("useTotalWorldTime", Boolean.toString(useTotalWorldTime));
                properties.setProperty("shaderParityFlip", Boolean.toString(shaderParityFlip));
                properties.setProperty("defineIsIris", Boolean.toString(defineIsIris));
                properties.setProperty("anisotropy", Integer.toString(anisotropy));
                Files.createDirectories(file.getParent());
                try (OutputStream out = Files.newOutputStream(file)) { properties.store(out, "Iris Cleanroom OpenGL settings; shaderpack selection is in shaders.properties"); }
            }
            loaded = true;
            LogManager.getLogger("iriscr").info("Port configuration loaded: enabled={}, anisotropy={}", enableIris, anisotropy);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read/write Iris port configuration " + file, failure);
        }
    }

    private static boolean booleanValue(Properties properties, String name, boolean fallback) {
        String value = properties.getProperty(name);
        if (value == null) return fallback;
        if (value.equalsIgnoreCase("true")) return true;
        if (value.equalsIgnoreCase("false")) return false;
        throw new IllegalArgumentException("Invalid Iris boolean setting " + name);
    }

    private static int integerValue(Properties properties, String name, int fallback, int min, int max) {
        String value = properties.getProperty(name);
        if (value == null) return fallback;
        int parsed = Integer.parseInt(value);
        if (parsed < min || parsed > max) throw new IllegalArgumentException("Invalid Iris range for " + name);
        return parsed;
    }
    private IrisSettings() {}
}
