package iriscr;

import iriscr.platform.IrisBootstrap;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;

@Mod(modid = "iriscr", name = "Vitrea", version = BuildInfo.VERSION,
    clientSideOnly = true, acceptableRemoteVersions = "*",
    dependencies = "required-after:glsmspike;required-after:celeritas")
public final class IrisCrMod {
    @Mod.EventHandler
    public void init(FMLInitializationEvent event) { IrisBootstrap.modInit(); }
}
