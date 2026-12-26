package com.vltno.timeloop.fabric.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.vltno.timeloop.client.LoopScreen;
import com.vltno.timeloop.client.MissingMocapScreen;
import com.vltno.timeloop.fabric.TimeLoopFabric;
import com.vltno.timeloop.network.StatePayload;
import com.vltno.timeloop.network.StateRequestPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public class TimeLoopFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (TimeLoopFabric.isMocapMissing()) {
            ClientTickEvents.END_CLIENT_TICK.register(MissingMocapScreen::onClientTick);
            return;
        }

        KeyMapping openGui = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.timeloop.open_gui", InputConstants.KEY_J, "key.category.timeloop.main"));
        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            while (openGui.consumeClick()) {
                if (minecraft.player != null) minecraft.setScreen(new LoopScreen());
            }
        });

        LoopScreen.stateRequester = () -> {
            if (!ClientPlayNetworking.canSend(StateRequestPayload.ID)) return false;
            ClientPlayNetworking.send(StateRequestPayload.ID, PacketByteBufs.empty());
            return true;
        };
        ClientPlayNetworking.registerGlobalReceiver(StatePayload.ID, (client, handler, buffer, sender) -> {
            StatePayload payload = new StatePayload(buffer);
            client.execute(() -> LoopScreen.onState(payload.json()));
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && Minecraft.getInstance().screen instanceof LoopScreen screen) screen.onMessage(message);
        });
    }
}
