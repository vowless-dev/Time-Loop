package com.vltno.timeloop.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** State of the loop as JSON, displayed by the menu. */
public record StatePayload(String json) implements CustomPacketPayload {
    private static final int MAX_LENGTH = 1 << 18;
    public static final CustomPacketPayload.Type<StatePayload> TYPE = new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("timeloop", "state"));
    public static final StreamCodec<FriendlyByteBuf, StatePayload> CODEC = StreamCodec.of((buffer, payload) -> buffer.writeUtf(payload.json, MAX_LENGTH), buffer -> new StatePayload(buffer.readUtf(MAX_LENGTH)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
