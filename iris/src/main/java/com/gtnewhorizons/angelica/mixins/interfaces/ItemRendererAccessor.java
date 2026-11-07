package com.gtnewhorizons.angelica.mixins.interfaces;

import net.minecraft.item.ItemStack;
import net.minecraft.client.renderer.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemRenderer.class)
public interface ItemRendererAccessor {

    @Accessor("itemStackMainHand") ItemStack angelica$getItemToRender();
    @Accessor("itemStackOffHand") ItemStack iriscr$getOffHandItemToRender();
}
