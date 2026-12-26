package com.vltno.timeloop.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** State of the loop as JSON, displayed by the menu. */
public record StatePayload(String json) implements CustomPacketPayload {
    private static final int MAX_LENGTH = 1 << 18;
    public static final ResourceLocation ID = new ResourceLocation("timeloop", "state");

    public StatePayload(FriendlyByteBuf buffer) {
        this(buffer.readUtf(MAX_LENGTH));
    }

    @Override
    public void write(FriendlyByteBuf buffer) {
        buffer.writeUtf(json, MAX_LENGTH);
    }

    @Override
    public @NotNull ResourceLocation id() {
        return ID;
    }
}
