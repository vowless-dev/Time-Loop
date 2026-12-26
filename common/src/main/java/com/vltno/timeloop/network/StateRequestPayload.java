package com.vltno.timeloop.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Sent by the menu to get StatePayload. */
public record StateRequestPayload() {
    public static final ResourceLocation ID = new ResourceLocation("timeloop", "request_state");

    public StateRequestPayload(FriendlyByteBuf buffer) {
        this();
    }

    public void write(FriendlyByteBuf buffer) {}
}
