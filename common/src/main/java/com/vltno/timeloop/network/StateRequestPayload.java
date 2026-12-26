package com.vltno.timeloop.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** Sent by the menu to get StatePayload. */
public record StateRequestPayload() implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<StateRequestPayload> TYPE = new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("timeloop", "request_state"));
    public static final StreamCodec<FriendlyByteBuf, StateRequestPayload> CODEC = StreamCodec.of((buffer, payload) -> {}, buffer -> new StateRequestPayload());

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
