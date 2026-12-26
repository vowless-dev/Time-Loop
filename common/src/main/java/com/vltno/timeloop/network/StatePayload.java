package com.vltno.timeloop.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** State of the loop as JSON, displayed by the menu. */
public record StatePayload(String json) {
    private static final int MAX_LENGTH = 1 << 18;
    public static final ResourceLocation ID = new ResourceLocation("timeloop", "state");

    public StatePayload(FriendlyByteBuf buffer) {
        this(buffer.readUtf(MAX_LENGTH));
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeUtf(json, MAX_LENGTH);
    }
}
