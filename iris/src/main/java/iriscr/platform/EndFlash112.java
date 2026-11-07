package iriscr.platform;

/** Vanilla 1.12.2 has no Et Futurum end-flash renderer; report that capability explicitly. */
public final class EndFlash112 {
    public static boolean isAvailable() { return false; }
    public static float getIntensity(float tickDelta) { return 0f; }
    public static float getXAngle() { return 0f; }
    public static float getYAngle() { return 0f; }
    private EndFlash112() {}
}
