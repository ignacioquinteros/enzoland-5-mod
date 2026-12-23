package com.example.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/** Ventana pequena para escribir un texto (subtitulos, quien habla). Enter acepta, Esc cancela. */
public class TextPromptScreen extends Screen {

    private final Screen parent;
    private final String prompt;
    private final String initial;
    private final Consumer<String> onOk;
    private EditBox box;

    public TextPromptScreen(Screen parent, String prompt, String initial, Consumer<String> onOk) {
        super(Component.literal(prompt));
        this.parent = parent;
        this.prompt = prompt;
        this.initial = initial == null ? "" : initial;
        this.onOk = onOk;
    }

    @Override
    protected void init() {
        box = new EditBox(font, width / 2 - 150, height / 2 - 10, 300, 20, Component.literal(prompt));
        box.setMaxLength(200);
        box.setValue(initial);
        addRenderableWidget(box);
        setInitialFocus(box);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean shouldCloseOnEsc() { return false; }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    private int okX() { return width / 2 - 150; }
    private int cancelX() { return width / 2 + 10; }
    private int btnY() { return height / 2 + 20; }

    private void drawButton(GuiGraphics g, String label, int x, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + 140 && mouseY >= btnY() && mouseY < btnY() + 18;
        g.fill(x, btnY(), x + 140, btnY() + 18, hover ? 0xE0505050 : 0xC0202020);
        g.fill(x, btnY() + 17, x + 140, btnY() + 18, 0xFFFFD27F);
        g.drawString(font, label, x + (140 - font.width(label)) / 2, btnY() + 5, 0xFFFFFFFF, true);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0xA0000000);
        g.drawString(font, prompt, width / 2 - 150, height / 2 - 26, 0xFFFFD27F, true);
        super.render(g, mouseX, mouseY, partialTick); // dibuja el cuadro de texto
        drawButton(g, "Aceptar (Enter)", okX(), mouseX, mouseY);
        drawButton(g, "Cancelar (Esc)", cancelX(), mouseX, mouseY);
    }

    private void confirm() {
        String text = box.getValue();
        Minecraft.getInstance().setScreen(parent);
        onOk.accept(text);
    }

    private void cancel() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            confirm();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            cancel();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int mx = (int) event.x(), my = (int) event.y();
        if (my >= btnY() && my < btnY() + 18) {
            if (mx >= okX() && mx < okX() + 140) {
                confirm();
                return true;
            }
            if (mx >= cancelX() && mx < cancelX() + 140) {
                cancel();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }
}