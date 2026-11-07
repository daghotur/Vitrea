package iriscr.mixin;

import net.irisshaders.iris.api.v0.item.IrisItemLightProvider;
import net.minecraft.item.Item;
import org.spongepowered.asm.mixin.Mixin;

/** Supplies Iris held-item light uniforms for every native and modded item, as in Angelica's MixinItem. */
@Mixin(Item.class)
public abstract class ItemLightProviderMixin implements IrisItemLightProvider {}
