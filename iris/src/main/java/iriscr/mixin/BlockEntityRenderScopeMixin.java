package iriscr.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import iriscr.platform.ObjectRenderScopes;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.tileentity.TileEntity;
import org.spongepowered.asm.mixin.Mixin;

/** The shared dispatcher overload covers vanilla, modded and Forge fast TESR entry points. */
@Mixin(TileEntityRendererDispatcher.class)
public abstract class BlockEntityRenderScopeMixin {
    @WrapMethod(method = "render(Lnet/minecraft/tileentity/TileEntity;DDDFIF)V")
    private void iriscr$blockEntity(TileEntity tile, double x, double y, double z, float partialTicks, int destroyStage,
                                   float alpha, Operation<Void> original) {
        if (!ObjectRenderScopes.active()) {
            original.call(tile, x, y, z, partialTicks, destroyStage, alpha);
            return;
        }
        try (ObjectRenderScopes.Scope ignored = ObjectRenderScopes.blockEntity(tile)) {
            original.call(tile, x, y, z, partialTicks, destroyStage, alpha);
        }
    }

    @WrapMethod(method = "drawBatch", remap = false)
    private void iriscr$fastBatch(int pass, Operation<Void> original) {
        if (!ObjectRenderScopes.active()) {
            original.call(pass);
            return;
        }
        // Individual IDs were captured while each fast TESR wrote its vertices; the batch still needs its phase.
        try (ObjectRenderScopes.Scope ignored = ObjectRenderScopes.blockEntityBatch()) {
            original.call(pass);
        }
    }
}
