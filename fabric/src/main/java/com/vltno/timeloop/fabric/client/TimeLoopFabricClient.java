package com.vltno.timeloop.fabric.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.vltno.timeloop.client.LoopScreen;
import com.vltno.timeloop.client.MissingMocapScreen;
import com.vltno.timeloop.fabric.TimeLoopFabric;
import com.vltno.timeloop.network.StatePayload;
import com.vltno.timeloop.network.StateRequestPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

public class TimeLoopFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (TimeLoopFabric.isMocapMissing()) {
            ClientTickEvents.END_CLIENT_TICK.register(MissingMocapScreen::onClientTick);
            return;
        }

        KeyMapping openGui = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.timeloop.open_gui", InputConstants.KEY_J, KeyMapping.Category.register(Identifier.fromNamespaceAndPath("timeloop", "main"))));
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            while (openGui.consumeClick()) {
                if (minecraft.player != null) minecraft.gui.setScreen(new LoopScreen());
            }
        });

        LoopScreen.stateRequester = () -> {
            if (!ClientPlayNetworking.canSend(StateRequestPayload.TYPE)) return false;
            ClientPlayNetworking.send(new StateRequestPayload());
            return true;
        };
        ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (payload, context) -> context.client().execute(() -> LoopScreen.onState(payload.json())));
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && Minecraft.getInstance().gui.screen() instanceof LoopScreen screen) screen.onMessage(message);
        });
    }
}
