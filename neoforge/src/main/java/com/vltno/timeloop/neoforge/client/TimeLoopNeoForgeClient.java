package com.vltno.timeloop.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.vltno.timeloop.client.LoopScreen;
import com.vltno.timeloop.client.MissingMocapScreen;
import com.vltno.timeloop.neoforge.TimeLoopNeoForge;
import com.vltno.timeloop.network.StateRequestPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import com.vltno.timeloop.neoforge.Network;
import net.minecraftforge.common.MinecraftForge;

public class TimeLoopNeoForgeClient {
    private static final String CATEGORY = "key.category.timeloop.main";
    private static final KeyMapping OPEN_GUI = new KeyMapping("key.timeloop.open_gui", InputConstants.KEY_J, CATEGORY);

    public static void init(IEventBus modEventBus) {
        if (TimeLoopNeoForge.isMocapMissing()) {
            MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> MissingMocapScreen.onClientTick(Minecraft.getInstance()));
            return;
        }

        modEventBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(OPEN_GUI);
        });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
            Minecraft minecraft = Minecraft.getInstance();
            while (OPEN_GUI.consumeClick()) {
                if (minecraft.player != null) minecraft.setScreen(new LoopScreen());
            }
        });
        MinecraftForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) -> {
            if (!event.isOverlay() && Minecraft.getInstance().screen instanceof LoopScreen screen) screen.onMessage(event.getMessage());
        });

        LoopScreen.stateRequester = () -> {
            var connection = Minecraft.getInstance().getConnection();
            if (connection == null || !Network.CHANNEL.isRemotePresent(connection.getConnection())) return false;
            Network.CHANNEL.sendToServer(new StateRequestPayload());
            return true;
        };
    }
}
