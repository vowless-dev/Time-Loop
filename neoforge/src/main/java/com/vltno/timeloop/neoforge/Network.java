package com.vltno.timeloop.neoforge;

import com.vltno.timeloop.neoforge.client.LoopScreenAccess;
import com.vltno.timeloop.network.LoopState;
import com.vltno.timeloop.network.StatePayload;
import com.vltno.timeloop.network.StateRequestPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.NetworkRegistry;
import net.neoforged.neoforge.network.PlayNetworkDirection;
import net.neoforged.neoforge.network.simple.SimpleChannel;

public class Network {
    private static final String VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation("timeloop", "main"),
            () -> VERSION, version -> true, version -> true); // allows joining without this mod

    public static void register() {
        CHANNEL.messageBuilder(StateRequestPayload.class, 0, PlayNetworkDirection.PLAY_TO_SERVER)
                .encoder(StateRequestPayload::write).decoder(StateRequestPayload::new)
                .consumerMainThread((payload, context) -> CHANNEL.reply(LoopState.create(), context)).add();
        CHANNEL.messageBuilder(StatePayload.class, 1, PlayNetworkDirection.PLAY_TO_CLIENT)
                .encoder(StatePayload::write).decoder(StatePayload::new)
                .consumerMainThread((payload, context) -> LoopScreenAccess.onState(payload.json())).add();
    }
}
