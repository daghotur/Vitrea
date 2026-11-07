package iriscr.platform;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.List;
import net.coderbot.iris.Iris;
import net.coderbot.iris.config.IrisConfig;
import net.coderbot.iris.gui.option.IrisVideoSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.embeddedt.embeddium.impl.gui.framework.TextComponent;
import org.taumc.celeritas.api.OptionGUIConstructionEvent;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.control.SliderControl;
import org.taumc.celeritas.api.options.control.TickBoxControl;
import org.taumc.celeritas.api.options.structure.OptionGroup;
import org.taumc.celeritas.api.options.structure.OptionImpl;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.api.options.structure.OptionStorage;

/** Adds Iris Extras to Celeritas video settings and reports particle counters in F3. */
public final class IrisExtrasControls {
    private static final OptionStorage<IrisConfig> STORAGE = new OptionStorage<>() {
        @Override
        public IrisConfig getData() {
            return Iris.getIrisConfig();
        }

        @Override
        public void save() {
            try {
                getData().save();
            } catch (IOException failure) {
                Iris.logger.error("Could not save Iris Extras options", failure);
            }
        }
    };

    public static void register() {
        OptionGUIConstructionEvent.BUS.addListener(IrisExtrasControls::addPage);
        MinecraftForge.EVENT_BUS.register(new IrisExtrasControls());
    }

    private static void addPage(OptionGUIConstructionEvent event) {
        List<OptionGroup> groups = new ArrayList<>();
        groups.add(OptionGroup.createBuilder()
            .add(OptionImpl.createBuilder(boolean.class, STORAGE)
                .setId(OptionIdentifier.create("iriscr", "particle_frustum_culling", boolean.class))
                .setName(TextComponent.translatable("options.iris.particleFrustumCulling"))
                .setTooltip(TextComponent.translatable("options.iris.particleFrustumCulling.tooltip"))
                .setControl(TickBoxControl::new)
                .setBinding(IrisConfig::setParticleFrustumCullingEnabled, IrisConfig::isParticleFrustumCullingEnabled)
                .build())
            .add(OptionImpl.createBuilder(boolean.class, STORAGE)
                .setId(OptionIdentifier.create("iriscr", "block_breaking_particles", boolean.class))
                .setName(TextComponent.translatable("options.iris.extras.blockBreakingParticles"))
                .setTooltip(TextComponent.translatable("options.iris.extras.blockBreakingParticles.tooltip"))
                .setControl(TickBoxControl::new)
                .setBinding(IrisConfig::setBlockBreakingParticlesEnabled, IrisConfig::shouldRenderBlockBreakingParticles)
                .build())
            .build());

        OptionStorage<VarHandle> entityCulling = EntityCullingBinding.STORAGE;
        if (entityCulling != null) {
            groups.add(OptionGroup.createBuilder()
                .add(OptionImpl.createBuilder(boolean.class, entityCulling)
                    .setId(OptionIdentifier.create("iriscr", "entity_culling", boolean.class))
                    .setName(TextComponent.translatable("options.iris.extras.entityCulling"))
                    .setTooltip(TextComponent.translatable("options.iris.extras.entityCulling.tooltip"))
                    .setControl(TickBoxControl::new)
                    .setBinding((enabled, value) -> enabled.set((boolean) value), enabled -> (boolean) enabled.get())
                    .build())
                .build());
        }

        int maxShadowDistance = Math.max(32, IrisVideoSettings.shadowDistance);
        groups.add(OptionGroup.createBuilder()
            .add(OptionImpl.createBuilder(int.class, STORAGE)
                .setId(OptionIdentifier.create("iriscr", "shadow_distance", int.class))
                .setName(TextComponent.translatable("options.iris.shadowDistance"))
                .setTooltip(TextComponent.translatable(IrisVideoSettings.isShadowDistanceSliderEnabled()
                    ? "options.iris.shadowDistance.enabled" : "options.iris.shadowDistance.disabled"))
                .setControl(option -> new SliderControl(option, 0, maxShadowDistance, 1, IrisExtrasControls::formatShadowDistance))
                .setEnabledPredicate(IrisVideoSettings::isShadowDistanceSliderEnabled)
                .setBinding((config, value) -> {
                    if (IrisVideoSettings.isShadowDistanceSliderEnabled()) IrisVideoSettings.shadowDistance = value;
                }, config -> IrisVideoSettings.getOverriddenShadowDistance(IrisVideoSettings.shadowDistance))
                .build())
            .build());

        event.addPage(new OptionPage(OptionIdentifier.create("iriscr", "extras"),
            TextComponent.translatable("options.iris.extras"), groups));
    }

    private static TextComponent formatShadowDistance(int value) {
        if (IrisVideoSettings.isShadowDistanceSliderEnabled()) {
            return TextComponent.translatable("options.chunks", value);
        }
        int forced = IrisVideoSettings.getOverriddenShadowDistance(value);
        return forced >= 0
            ? TextComponent.translatable("options.iris.extras.shadowDistance.packValue", forced)
            : TextComponent.translatable("options.iris.extras.shadowDistance.pack");
    }

    private static final class EntityCullingBinding {
        private static final OptionStorage<VarHandle> STORAGE = findStorage();

        private static OptionStorage<VarHandle> findStorage() {
            if (!Loader.isModLoaded("entityculling")) return null;
            try {
                Class<?> mod = Class.forName("dev.tr7zw.entityculling.EntityCullingModBase", false,
                    IrisExtrasControls.class.getClassLoader());
                VarHandle enabled = MethodHandles.publicLookup().findStaticVarHandle(mod, "enabled", boolean.class);
                return () -> enabled;
            } catch (ReflectiveOperationException | LinkageError failure) {
                Iris.logger.warn("The installed EntityCulling does not expose the Iris Extras session toggle", failure);
                return null;
            }
        }
    }

    @SubscribeEvent
    public void onDebugText(RenderGameOverlayEvent.Text event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!mc.gameSettings.showDebugInfo || mc.world == null) return;
        String mode = Iris.getIrisConfig().isParticleFrustumCullingEnabled() ? "FRUSTUM" : "OFF";
        event.getRight().add(I18n.format("iris.particleFrustumCulling.debug", mode,
            ParticleFrustumCulling.getChecked(), ParticleFrustumCulling.getCulled()));
    }

    private IrisExtrasControls() {}
}
