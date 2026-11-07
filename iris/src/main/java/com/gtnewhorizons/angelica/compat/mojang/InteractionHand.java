package com.gtnewhorizons.angelica.compat.mojang;


import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

public enum InteractionHand {
    MAIN_HAND,
    OFF_HAND;

    public ItemStack getItemInHand(EntityPlayer player) {
        return this == OFF_HAND ? player.getHeldItemOffhand() : player.getHeldItemMainhand();
    }
}
