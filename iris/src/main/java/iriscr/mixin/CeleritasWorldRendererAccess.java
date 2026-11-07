package iriscr.mixin;

import org.embeddedt.embeddium.impl.render.terrain.SimpleWorldRenderer;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = SimpleWorldRenderer.class, remap = false)
public interface CeleritasWorldRendererAccess {
    @Accessor("currentViewport") void iriscr$setCurrentViewport(Viewport viewport);
}
