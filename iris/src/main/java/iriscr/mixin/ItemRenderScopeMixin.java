package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import iriscr.platform.ObjectRenderScopes;
import net.coderbot.iris.gbuffer_overrides.matching.SpecialCondition;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Item IDs also enclose Forge's built-in item renderer path; GUI calls after the world remain native. */
@Mixin(RenderItem.class)
public abstract class ItemRenderScopeMixin {
    @WrapMethod(method = "renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/renderer/block/model/IBakedModel;)V")
    private void iriscr$item(ItemStack stack, IBakedModel model, Operation<Void> original) {
        if (!ObjectRenderScopes.active()) {
            original.call(stack, model);
            return;
        }
        try (ObjectRenderScopes.Scope ignored = ObjectRenderScopes.item(stack)) {
            original.call(stack, model);
        }
    }

    @WrapMethod(method = "renderEffect(Lnet/minecraft/client/renderer/block/model/IBakedModel;)V")
    private void iriscr$itemGlint(IBakedModel model, Operation<Void> original) {
        if (!ObjectRenderScopes.active()) {
            original.call(model);
            return;
        }
        try (ObjectRenderScopes.Scope ignored = ObjectRenderScopes.special(SpecialCondition.GLINT)) {
            original.call(model);
        }
    }
}
