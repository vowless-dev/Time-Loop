package com.vltno.timeloop.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.vltno.timeloop.client.LoopScreen;
import com.vltno.timeloop.client.MissingMocapScreen;
import com.vltno.timeloop.neoforge.TimeLoopNeoForge;
import com.vltno.timeloop.network.StateRequestPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.event.TickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.common.NeoForge;

public class TimeLoopNeoForgeClient {
    private static final String CATEGORY = "key.category.timeloop.main";
    private static final KeyMapping OPEN_GUI = new KeyMapping("key.timeloop.open_gui", InputConstants.KEY_J, CATEGORY);

    public static void init(IEventBus modEventBus) {
        if (TimeLoopNeoForge.isMocapMissing()) {
            NeoForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> MissingMocapScreen.onClientTick(Minecraft.getInstance()));
            return;
        }

        modEventBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(OPEN_GUI);
        });
        NeoForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
            Minecraft minecraft = Minecraft.getInstance();
            while (OPEN_GUI.consumeClick()) {
                if (minecraft.player != null) minecraft.setScreen(new LoopScreen());
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) -> {
            if (!event.isOverlay() && Minecraft.getInstance().screen instanceof LoopScreen screen) screen.onMessage(event.getMessage());
        });

        LoopScreen.stateRequester = () -> {
            var connection = Minecraft.getInstance().getConnection();
            if (connection == null || !connection.isConnected(StateRequestPayload.ID)) return false;
            PacketDistributor.SERVER.noArg().send(new StateRequestPayload());
            return true;
        };
    }
}
