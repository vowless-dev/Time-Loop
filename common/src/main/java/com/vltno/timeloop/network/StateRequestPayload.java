package com.vltno.timeloop.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** Sent by the menu to get StatePayload. */
public record StateRequestPayload() implements CustomPacketPayload {
    public static final ResourceLocation ID = new ResourceLocation("timeloop", "request_state");

    public StateRequestPayload(FriendlyByteBuf buffer) {
        this();
    }

    @Override
    public void write(FriendlyByteBuf buffer) {}

    @Override
    public @NotNull ResourceLocation id() {
        return ID;
    }
}
