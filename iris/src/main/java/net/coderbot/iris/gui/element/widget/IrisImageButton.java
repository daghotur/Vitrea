package net.coderbot.iris.gui.element.widget;

import com.gtnewhorizons.angelica.glsm.GLSMBlend;
import com.gtnewhorizons.angelica.glsm.GLSMTextures;
import net.minecraftforge.fml.client.config.GuiUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

import java.util.function.Consumer;

public class IrisImageButton extends IrisButton {
    private final ResourceLocation textureLocation;
    private final int xTexStart;
    private final int yTexStart;
    private final int yDiffTex;

    public IrisImageButton(int x, int y, int width, int height, int xTexStart, int yTexStart, int yDiffTex, ResourceLocation resourceLocation,Consumer<IrisButton> onPress) {
        super(x, y, width, height, "", onPress);

        this.textureLocation = resourceLocation;
        this.xTexStart = xTexStart;
        this.yTexStart = yTexStart;
        this.yDiffTex = yDiffTex;
    }


    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if(!this.visible) {
            return;
        }

        int yTex = this.yTexStart;
        this.hovered/*isMouseOver*/ = mouseX >= this.x && mouseY >= this.y && mouseX < this.x + this.width && mouseY < this.y + this.height;
        if(this.getHoverState(this.hovered) == 2) {
            yTex += this.yDiffTex;
        }

        // Sets RenderSystem to use solid white as the tint color for blend mode, and enables blend mode
        GLSMBlend.glBlendColor(1.0f, 1.0f, 1.0f, 1.0f);
        GLSMBlend.enableBlend();

        // Sets RenderSystem to be able to use textures when drawing
        GLSMTextures.enableTexture();
        mc.getTextureManager().bindTexture(this.textureLocation);

        // Draw the texture to the screen
        GuiUtils.drawTexturedModalRect(this.x, this.y, this.xTexStart, yTex, width, height, 256);

    }

}
