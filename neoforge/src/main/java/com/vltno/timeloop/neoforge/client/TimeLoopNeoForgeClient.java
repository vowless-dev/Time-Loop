package com.vltno.timeloop.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.vltno.timeloop.client.LoopScreen;
import com.vltno.timeloop.client.MissingMocapScreen;
import com.vltno.timeloop.neoforge.TimeLoopNeoForge;
import com.vltno.timeloop.network.StateRequestPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = "timeloop", dist = Dist.CLIENT)
public class TimeLoopNeoForgeClient {
    private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(ResourceLocation.fromNamespaceAndPath("timeloop", "main"));
    private static final KeyMapping OPEN_GUI = new KeyMapping("key.timeloop.open_gui", InputConstants.KEY_J, CATEGORY);

    public TimeLoopNeoForgeClient(IEventBus modEventBus) {
        if (TimeLoopNeoForge.isMocapMissing()) {
            NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> MissingMocapScreen.onClientTick(Minecraft.getInstance()));
            return;
        }

        modEventBus.addListener(RegisterKeyMappingsEvent.class, event -> {
            event.registerCategory(CATEGORY);
            event.register(OPEN_GUI);
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
            Minecraft minecraft = Minecraft.getInstance();
            while (OPEN_GUI.consumeClick()) {
                if (minecraft.player != null) minecraft.setScreen(new LoopScreen());
            }
        });
        NeoForge.EVENT_BUS.addListener(ClientChatReceivedEvent.System.class, event -> {
            if (!event.isOverlay() && Minecraft.getInstance().screen instanceof LoopScreen screen) screen.onMessage(event.getMessage());
        });

        LoopScreen.stateRequester = () -> {
            var connection = Minecraft.getInstance().getConnection();
            if (connection == null || !connection.hasChannel(StateRequestPayload.TYPE)) return false;
            ClientPacketDistributor.sendToServer(new StateRequestPayload());
            return true;
        };
    }
}
