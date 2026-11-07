package net.coderbot.iris.gui.element;

import com.gtnewhorizons.angelica.glsm.GLSMEnable;
import com.gtnewhorizons.angelica.glsm.GLSMRasterizer;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiSlot;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

// TODO: look into GuiListExtended & GuiSelectStringEntries
public abstract class IrisGuiSlot extends GuiSlot {
    @Setter @Getter protected boolean renderBackground = true;
    boolean scrolling = false;

    protected IrisGuiSlot(Minecraft mc, int width, int height, int top, int bottom, int slotHeight) {
        super(mc, width, height, top, bottom, slotHeight);
        // Set Center Vertically to false
        this.centerListVertically = false;
        this.headerPadding = 2;
    }

    @Override
    protected void drawContainerBackground(Tessellator tessellator) {
        if (this.renderBackground) {
            super.drawContainerBackground(tessellator);
        }
    }

    @Override
    protected int getScrollBarX() {
        // Position the scrollbar at the rightmost edge of the screen.
        // By default, the scrollbar is positioned moderately offset from the center.
        return this.width - 6;
    }

    @Override
    public int getSlotIndexFromScreenCoords/*getSlotIndexFromScreenCoords*/(int x, int y) {
        final int left = this.left + this.width / 2 - this.getListWidth() / 2 + hitLeftInset() + hitXShift();
        final int right = this.left + this.width / 2 + this.getListWidth() / 2 - hitRightInset() + hitXShift();
        final int relativeY = y - this.top + (int) this.amountScrolled - hitYOffset();
        final int index = relativeY / this.slotHeight;
        if (y <= this.top || y >= this.bottom) {
            return -1;
        }
        return x < this.getScrollBarX() && x >= left && x <= right && index >= 0 && relativeY >= 0 && index < this.getSize() ? index : -1;
    }

    @Override
    protected void elementClicked(int index, boolean doubleClick, int mouseX, int mouseY) {
        // Do nothing
    }

    protected boolean elementClicked(int index, boolean doubleClick, int mouseX, int mouseY, int button) {
        return false;
    }

    protected int hitYOffset() {
        return 4;
    }

    protected int hitRightInset() {
        return 0;
    }

    protected int hitLeftInset() {
        return 0;
    }

    protected int hitXShift() {
        return 0;
    }


    public boolean mouseClicked(int mouseX, int mouseY, int mouseButton) {
        if (!this.getEnabled/*enabled*/()) {
            return false;
        }
        final int size = this.getSize();
        final int scrollBarX = this.getScrollBarX();
        final int rightEdge = scrollBarX + 6;
        final int elementLeft = this.width / 2 - this.getListWidth() / 2 + hitLeftInset() + hitXShift();
        final int elementRight = this.width / 2 + this.getListWidth() / 2 - hitRightInset() + hitXShift();
        final int relativeY = mouseY - this.top + (int) this.amountScrolled - hitYOffset();
        boolean handled = false;
        final boolean leftMouseDown = Mouse.isButtonDown(0);
        final boolean rightMouseDown = Mouse.isButtonDown(1);

        if (mouseX <= this.left || mouseX >= this.right || mouseY <= this.top || mouseY >= this.bottom) {
            return false;
        }
        if (leftMouseDown && mouseX >= scrollBarX && mouseX <= rightEdge) {
            scrolling = true;
            this.initialClickY = mouseY;

            int contentOverflow = this.getMaxScroll/*getMaxScroll*/();
            if (contentOverflow < 1) {
                contentOverflow = 1;
            }

            int scrollPosSize = (this.bottom - this.top) * (this.bottom - this.top) / this.getContentHeight();
            if (scrollPosSize < 32) {
                scrollPosSize = 32;
            }
            if (scrollPosSize > this.bottom - this.top - 8) {
                scrollPosSize = this.bottom - this.top - 8;
            }

            this.scrollMultiplier = -1.0F / ((float) (this.bottom - this.top - scrollPosSize) / (float) contentOverflow);
        } else if ((leftMouseDown || rightMouseDown)) {
            final int index = relativeY / this.slotHeight;

            if (mouseX >= elementLeft && mouseX <= elementRight && index >= 0 && relativeY >= 0 && index < size) {
                final boolean doubleCLick = index == this.selectedElement && Minecraft.getSystemTime() - this.lastClicked < 250L;

                handled = this.elementClicked(index, doubleCLick, mouseX, mouseY, mouseButton);
                this.selectedElement = index;
                this.lastClicked = Minecraft.getSystemTime();
            } else if (mouseX >= elementLeft && mouseX <= elementRight && relativeY < 0) {
                this.clickedHeader(mouseX - elementLeft, mouseY - this.top + (int) this.amountScrolled - 4);
            }
        }

        return handled;
    }

    public boolean mouseReleased(int mouseX, int mouseY, int button) {
        scrolling = false;
        return false;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.drawBackground();
        final int scrollBarX = this.getScrollBarX();
        final int rightEdge = scrollBarX + 6;
        final byte offset = 4;


        // Scrollbar nonsense
        if (scrolling) {
            this.amountScrolled -= ((float) mouseY - this.initialClickY) * this.scrollMultiplier;
            this.initialClickY = mouseY;
        }

        this.bindAmountScrolled();
        GLSMEnable.glDisable(GL11.GL_LIGHTING);
        GLSMEnable.glDisable(GL11.GL_FOG);
        final Tessellator tessellator = Tessellator.getInstance();
        drawContainerBackground(tessellator);
        final int elementRight = this.left + this.width / 2 - this.getListWidth() / 2 + 2;
        final int relativeY = this.top + 4 - (int) this.amountScrolled;

        if (this.hasListHeader) {
            this.drawListHeader(elementRight, relativeY, tessellator);
        }

        this.drawSelectionBox(elementRight, relativeY, mouseX, mouseY, partialTicks);
        GLSMEnable.glDisable(GL11.GL_DEPTH_TEST);
        this.overlayBackground(0, this.top, 255, 255);
        this.overlayBackground(this.bottom, this.height, 255, 255);
        GLSMEnable.glEnable(GL11.GL_BLEND);
        OpenGlHelper.glBlendFunc(770, 771, 0, 1);
        GLSMEnable.glDisable(GL11.GL_ALPHA_TEST);
        GLSMRasterizer.glShadeModel(GL11.GL_SMOOTH);
        GLSMEnable.glDisable(GL11.GL_TEXTURE_2D);
        iriscr.platform.GuiDraw.begin();
        iriscr.platform.GuiDraw.color(0, 0);
        iriscr.platform.GuiDraw.vertex(this.left, (this.top + offset), 0.0D, 0.0D, 1.0D);
        iriscr.platform.GuiDraw.vertex(this.right, (this.top + offset), 0.0D, 1.0D, 1.0D);
        iriscr.platform.GuiDraw.color(0, 255);
        iriscr.platform.GuiDraw.vertex(this.right, this.top, 0.0D, 1.0D, 0.0D);
        iriscr.platform.GuiDraw.vertex(this.left, this.top, 0.0D, 0.0D, 0.0D);
        iriscr.platform.GuiDraw.draw();
        iriscr.platform.GuiDraw.begin();
        iriscr.platform.GuiDraw.color(0, 255);
        iriscr.platform.GuiDraw.vertex(this.left, this.bottom, 0.0D, 0.0D, 1.0D);
        iriscr.platform.GuiDraw.vertex(this.right, this.bottom, 0.0D, 1.0D, 1.0D);
        iriscr.platform.GuiDraw.color(0, 0);
        iriscr.platform.GuiDraw.vertex(this.right, (this.bottom - offset), 0.0D, 1.0D, 0.0D);
        iriscr.platform.GuiDraw.vertex(this.left, (this.bottom - offset), 0.0D, 0.0D, 0.0D);
        iriscr.platform.GuiDraw.draw();

        // Draw scrollbar if needed
        final int contentOverflow = this.getMaxScroll();
        if (contentOverflow > 0) {
            registerScrollButtons(7, 8);
            int scrollPosSize = (this.bottom - this.top) * (this.bottom - this.top) / this.getContentHeight();

            if (scrollPosSize < 32) {
                scrollPosSize = 32;
            }

            if (scrollPosSize > this.bottom - this.top - 8) {
                scrollPosSize = this.bottom - this.top - 8;
            }

            int scrollPos = (int) this.amountScrolled * (this.bottom - this.top - scrollPosSize) / contentOverflow + this.top;

            if (scrollPos < this.top) {
                scrollPos = this.top;
            }

            iriscr.platform.GuiDraw.begin();
            iriscr.platform.GuiDraw.color(0, 255);
            iriscr.platform.GuiDraw.vertex(scrollBarX, this.bottom, 0.0D, 0.0D, 1.0D);
            iriscr.platform.GuiDraw.vertex(rightEdge, this.bottom, 0.0D, 1.0D, 1.0D);
            iriscr.platform.GuiDraw.vertex(rightEdge, this.top, 0.0D, 1.0D, 0.0D);
            iriscr.platform.GuiDraw.vertex(scrollBarX, this.top, 0.0D, 0.0D, 0.0D);
            iriscr.platform.GuiDraw.draw();
            iriscr.platform.GuiDraw.begin();
            iriscr.platform.GuiDraw.color(8421504, 255);
            iriscr.platform.GuiDraw.vertex(scrollBarX, (scrollPos + scrollPosSize), 0.0D, 0.0D, 1.0D);
            iriscr.platform.GuiDraw.vertex(rightEdge, (scrollPos + scrollPosSize), 0.0D, 1.0D, 1.0D);
            iriscr.platform.GuiDraw.vertex(rightEdge, scrollPos, 0.0D, 1.0D, 0.0D);
            iriscr.platform.GuiDraw.vertex(scrollBarX, scrollPos, 0.0D, 0.0D, 0.0D);
            iriscr.platform.GuiDraw.draw();
            iriscr.platform.GuiDraw.begin();
            iriscr.platform.GuiDraw.color(12632256, 255);
            iriscr.platform.GuiDraw.vertex(scrollBarX, (scrollPos + scrollPosSize - 1), 0.0D, 0.0D, 1.0D);
            iriscr.platform.GuiDraw.vertex((rightEdge - 1), (scrollPos + scrollPosSize - 1), 0.0D, 1.0D, 1.0D);
            iriscr.platform.GuiDraw.vertex((rightEdge - 1), scrollPos, 0.0D, 1.0D, 0.0D);
            iriscr.platform.GuiDraw.vertex(scrollBarX, scrollPos, 0.0D, 0.0D, 0.0D);
            iriscr.platform.GuiDraw.draw();
        }

        GLSMEnable.glEnable(GL11.GL_TEXTURE_2D);
        GLSMRasterizer.glShadeModel(GL11.GL_FLAT);
        GLSMEnable.glEnable(GL11.GL_ALPHA_TEST);
        GLSMEnable.glDisable(GL11.GL_BLEND);
    }
    @Override
    protected final void drawSlot(int index, int x, int y, int height, int mouseX, int mouseY, float partialTicks) {
        drawSlot(index, x, y, height, Tessellator.getInstance(), mouseX, mouseY);
    }

    protected abstract void drawSlot(int index, int x, int y, int height, Tessellator tessellator, int mouseX, int mouseY);

    @Override
    public void handleMouseInput() {
        if (!getEnabled() || !isMouseYWithinSlotBounds(mouseY)) return;
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scrollBy((wheel > 0 ? -1 : 1) * slotHeight / 2);
    }

}
