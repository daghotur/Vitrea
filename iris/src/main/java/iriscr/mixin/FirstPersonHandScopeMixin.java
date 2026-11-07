package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import iriscr.checks.RenderScopeChecks;
import iriscr.platform.ObjectRenderScopes;
import net.coderbot.iris.pipeline.HandRenderer;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Selects each native hand before Forge's callback as well as the vanilla draw, so custom hands are not drawn twice. */
@Mixin(ItemRenderer.class)
public abstract class FirstPersonHandScopeMixin {
    private static boolean iriscr$selected(ItemStack stack) {
        final HandRenderer hand = HandRenderer.INSTANCE;
        return !hand.isActive() || hand.isRenderingSolid() != hand.isItemTranslucent(stack);
    }

    @WrapOperation(method = "renderItemInFirstPerson(F)V", require = 2, expect = 2, at = @At(value = "INVOKE", remap = false,
        target = "Lnet/minecraftforge/client/ForgeHooksClient;renderSpecificFirstPersonHand(Lnet/minecraft/util/EnumHand;FFFFLnet/minecraft/item/ItemStack;)Z"))
    private boolean iriscr$forgeHand(EnumHand hand, float partialTicks, float pitch, float swing, float equip, ItemStack stack,
                                    Operation<Boolean> original) {
        final boolean selected = iriscr$selected(stack);
        RenderScopeChecks.hand("forge", hand, stack, selected);
        if (!selected) return true;
        if (!ObjectRenderScopes.active()) return original.call(hand, partialTicks, pitch, swing, equip, stack);
        try (ObjectRenderScopes.Scope ignored = ObjectRenderScopes.item(stack)) {
            return original.call(hand, partialTicks, pitch, swing, equip, stack);
        }
    }

    @WrapMethod(method = "renderItemInFirstPerson(Lnet/minecraft/client/entity/AbstractClientPlayer;FFLnet/minecraft/util/EnumHand;FLnet/minecraft/item/ItemStack;F)V")
    private void iriscr$vanillaHand(AbstractClientPlayer player, float partialTicks, float pitch, EnumHand hand, float swing,
                                   ItemStack stack, float equip, Operation<Void> original) {
        final boolean selected = iriscr$selected(stack);
        RenderScopeChecks.hand("vanilla", hand, stack, selected);
        if (!selected) return;
        if (!ObjectRenderScopes.active()) {
            original.call(player, partialTicks, pitch, hand, swing, stack, equip);
            return;
        }
        try (ObjectRenderScopes.Scope ignored = ObjectRenderScopes.item(stack)) {
            original.call(player, partialTicks, pitch, hand, swing, stack, equip);
        }
    }
}
