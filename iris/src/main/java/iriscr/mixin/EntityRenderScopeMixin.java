package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import iriscr.platform.ObjectRenderScopes;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

/** Captures IDs for every native RenderManager renderer, including nested entity renders from TESRs. */
@Mixin(RenderManager.class)
public abstract class EntityRenderScopeMixin {
    @WrapMethod(method = "renderEntity(Lnet/minecraft/entity/Entity;DDDFFZ)V")
    private void iriscr$entity(Entity entity, double x, double y, double z, float yaw, float partialTicks, boolean debug,
                               Operation<Void> original) {
        if (!ObjectRenderScopes.active()) {
            original.call(entity, x, y, z, yaw, partialTicks, debug);
            return;
        }
        try (ObjectRenderScopes.Scope ignored = ObjectRenderScopes.entity(entity)) {
            original.call(entity, x, y, z, yaw, partialTicks, debug);
        }
    }
}
