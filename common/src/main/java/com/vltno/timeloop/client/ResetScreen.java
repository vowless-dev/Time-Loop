package com.vltno.timeloop.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Asks to confirm the reset, as it deletes the recordings and scenes of the loop. */
public class ResetScreen extends Screen {
    private static final int WIDTH = 220;
    private final @Nullable Screen previous;

    public ResetScreen(@Nullable Screen previous) {
        super(Component.literal("Reset the loop"));
        this.previous = previous;
    }

    @Override
    protected void init() {
        int x = (width - WIDTH) / 2, y = height / 2 - 50;
        addRenderableWidget(new StringWidget(x, y - 24, WIDTH, 9, title, font));
        MultiLineTextWidget text = new MultiLineTextWidget(x, y - 8, Component.literal(
                "The looped players will be gone, their recordings and scenes are deleted and the loop starts over."), font);
        text.setMaxWidth(WIDTH);
        text.setCentered(true);
        addRenderableWidget(text);

        y += 30;
        addRenderableWidget(Button.builder(Component.literal("Delete and reset"), button -> confirm())
                .tooltip(Tooltip.create(Component.literal("Runs /loop reset confirm")))
                .bounds(x, y, WIDTH, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose()).bounds(x, y + 24, WIDTH, 20).build());
    }

    private void confirm() {
        if (minecraft.getConnection() != null) minecraft.getConnection().sendCommand("loop reset confirm");
        onClose();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(previous);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
