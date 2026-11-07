package iriscr.mixin;

import net.minecraft.client.renderer.entity.RenderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderManager.class)
public interface RenderManagerAccess {
    @Accessor("renderPosX") double iriscr$getRenderPosX();
    @Accessor("renderPosY") double iriscr$getRenderPosY();
    @Accessor("renderPosZ") double iriscr$getRenderPosZ();
}
