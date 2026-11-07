package iriscr.mixin;

import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProvider;
import com.gtnewhorizons.angelica.rendering.celeritas.api.IrisShaderProviderHolder;
import iriscr.checks.TerrainWorldChecks;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.render.chunk.RenderPassConfiguration;
import org.embeddedt.embeddium.impl.render.chunk.ShaderChunkRenderer;
import org.embeddedt.embeddium.impl.render.chunk.fog.FogService;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderInterface;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Celeritas draws a terrain pass with the shader pack's program while Iris terrain is active; end() is unchanged. */
@Mixin(value = ShaderChunkRenderer.class, remap = false)
public abstract class ShaderChunkRendererMixin {
    @Shadow protected GlProgram<ChunkShaderInterface> activeProgram;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void iriscr$configuration(RenderDevice device, RenderPassConfiguration<?> configuration, FogService fog, CallbackInfo ci) {
        final IrisShaderProvider provider = IrisShaderProviderHolder.getProvider();
        if (provider != null) provider.setRenderPassConfiguration(configuration);
    }

    @Inject(method = "begin", at = @At("HEAD"), cancellable = true)
    private void iriscr$irisProgram(TerrainRenderPass pass, CallbackInfo ci) {
        final IrisShaderProvider provider = IrisShaderProviderHolder.getProvider();
        final boolean active = provider != null && provider.isShadersEnabled();
        final GlProgram<ChunkShaderInterface> override = active ? provider.getShaderOverride(pass) : null;
        if (TerrainWorldChecks.OBSERVE_PASSES) TerrainWorldChecks.terrainPass(pass, active, override);
        if (override == null) return;
        pass.startDrawing();
        activeProgram = override;
        override.bind();
        override.getInterface().setupState(pass);
        if (TerrainWorldChecks.OBSERVE_PASSES) TerrainWorldChecks.irisProgramBound(pass, override);
        ci.cancel();
    }
}
