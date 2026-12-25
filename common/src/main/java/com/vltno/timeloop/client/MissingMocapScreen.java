package com.vltno.timeloop.client;

import com.vltno.timeloop.MocapCheck;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

import java.net.URI;

public class MissingMocapScreen {
    private static boolean shown = false;

    /** Shows the message once, after the main menu is opened. */
    public static void onClientTick(Minecraft minecraft) {
        if (shown || !(minecraft.gui.screen() instanceof TitleScreen titleScreen)) return;
        shown = true;

        minecraft.gui.setScreen(new ConfirmScreen(download -> {
            if (download) Util.getPlatform().openUri(URI.create(MocapCheck.DOWNLOAD_URL));
            minecraft.gui.setScreen(titleScreen);
        }, Component.literal("Mocap Plus is missing"), Component.literal(MocapCheck.getMessage()), Component.literal("Download"), Component.literal("Close")));
    }
}
