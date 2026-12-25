package com.vltno.timeloop.fabric.client;

import com.vltno.timeloop.client.MissingMocapScreen;
import com.vltno.timeloop.fabric.TimeLoopFabric;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public class TimeLoopFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (TimeLoopFabric.isMocapMissing()) {
            ClientTickEvents.END_CLIENT_TICK.register(MissingMocapScreen::onClientTick);
        }
    }
}
