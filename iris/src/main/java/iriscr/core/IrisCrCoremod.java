package iriscr.core;

import iriscr.config.IrisSettings;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.launchwrapper.Launch;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import zone.rong.mixinbooter.IEarlyMixinLoader;

@IFMLLoadingPlugin.MCVersion("1.12.2")
@IFMLLoadingPlugin.TransformerExclusions("iriscr.core.")
public final class IrisCrCoremod implements IFMLLoadingPlugin, IEarlyMixinLoader {
    public IrisCrCoremod() {
        Path game = Launch.minecraftHome == null ? Path.of(System.getProperty("user.dir")) : Launch.minecraftHome.toPath();
        IrisSettings.load(game);
    }
    @Override public List<String> getMixinConfigs() {
        return List.of("mixins.iris-cr.json", "mixins.iris-cr-access.json");
    }
    @Override public String[] getASMTransformerClass() { return new String[0]; }
    @Override public String getModContainerClass() { return null; }
    @Override public String getSetupClass() { return null; }
    @Override public void injectData(Map<String, Object> data) {}
    @Override public String getAccessTransformerClass() { return null; }
}
