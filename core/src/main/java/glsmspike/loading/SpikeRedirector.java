package glsmspike.loading;

import com.gtnewhorizons.angelica.glsm.loading.ClassDump;
import com.gtnewhorizons.angelica.glsm.loading.ModRedirector;

/** Офлайн-ядро редиректора: оборачивает GLSMRedirector, пакет glsmspike.loading выводится из переписывания. */
public final class SpikeRedirector {

    private static final ClassDump DUMP = new ClassDump(Boolean.getBoolean("glsmspike.dumpClass"));

    public static ModRedirector create() {
        // Топология Э2-2 (STAGE2.md §5.1): исключение org.taumc.celeritas.lwjgl.lwjgl3. снято —
        // GL Celeritas через сервис LWJGL3Service идёт под редиректором, как на GTNH. Петлю sync
        // рвёт BackendSyncRedirect с мостом Lwjgl3SyncBridge; мост исключён — иначе его вызовы
        // GL32C снова уйдут в GLSMBuffers, и петля вернётся (R3-03, попытка 13).
        // KhrDebugLog зовёт GL мимо GLSM: контрольная ошибка при регистрации должна дойти до драйвера (R4-01)
        return new ModRedirector(
                DUMP,
                "glsmspike.loading",
                "glsmspike.loading.rfb.Lwjgl3SyncBridge",
                "glsmspike.KhrDebugLog");
    }

    private SpikeRedirector() {}
}
