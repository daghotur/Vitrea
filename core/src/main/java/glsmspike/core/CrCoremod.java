package glsmspike.core;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import zone.rong.mixinbooter.IEarlyMixinLoader;

/** Coremod спайка под Cleanroom (SPIKE-CLEANROOM.md §6.2): ранний конфиг миксинов и трансформеры Foundation.
 * В отличие от SpikeCoremod — без Lwjgl3ifyExclusions (RFB) и без ссылок на org.lwjgl: LWJGLY должен
 * увидеть первую загрузку каждого класса org.lwjgl (§3.3). */
@IFMLLoadingPlugin.MCVersion("1.12.2")
public class CrCoremod implements IFMLLoadingPlugin, IEarlyMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        return Collections.singletonList("mixins.glsmspike-cr.json");
    }

    @Override
    public String[] getASMTransformerClass() {
        return new String[] {
            "glsmspike.loading.cr.CrRedirectTransformer", "glsmspike.loading.cr.CrTessellatorBridge"
        };
    }

    @Override
    public String getModContainerClass() {
        return null;
    }

    @Override
    public String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> data) {}

    @Override
    public String getAccessTransformerClass() {
        return null;
    }
}
