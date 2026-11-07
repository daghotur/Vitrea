package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import iriscr.platform.ObjectRenderScopes;
import net.coderbot.iris.gbuffer_overrides.matching.SpecialCondition;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.inventory.EntityEquipmentSlot;
import org.spongepowered.asm.mixin.Mixin;

/** The native armor layer owns its item ID, while glint uses the special glint program with a neutral item ID. */
@Mixin(LayerArmorBase.class)
public abstract class ArmorRenderScopeMixin {
    @WrapMethod(method = "renderArmorLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFFLnet/minecraft/inventory/EntityEquipmentSlot;)V")
    private void iriscr$armor(EntityLivingBase entity, float swing, float swingAmount, float partialTicks, float age,
                              float yaw, float pitch, float scale, EntityEquipmentSlot slot, Operation<Void> original) {
        if (!ObjectRenderScopes.active()) {
            original.call(entity, swing, swingAmount, partialTicks, age, yaw, pitch, scale, slot);
            return;
        }
        try (ObjectRenderScopes.Scope ignored = ObjectRenderScopes.item(entity.getItemStackFromSlot(slot))) {
            original.call(entity, swing, swingAmount, partialTicks, age, yaw, pitch, scale, slot);
        }
    }

    @WrapMethod(method = "renderEnchantedGlint")
    private static void iriscr$armorGlint(RenderLivingBase<?> renderer, EntityLivingBase entity, ModelBase model, float swing,
                                          float swingAmount, float partialTicks, float age, float yaw, float pitch, float scale,
                                          Operation<Void> original) {
        if (!ObjectRenderScopes.active()) {
            original.call(renderer, entity, model, swing, swingAmount, partialTicks, age, yaw, pitch, scale);
            return;
        }
        try (ObjectRenderScopes.Scope ignored = ObjectRenderScopes.special(SpecialCondition.GLINT)) {
            original.call(renderer, entity, model, swing, swingAmount, partialTicks, age, yaw, pitch, scale);
        }
    }
}
