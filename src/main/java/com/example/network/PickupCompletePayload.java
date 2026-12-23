package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// C2S: el cliente termino de mantener F cerca de una instancia.
public record PickupCompletePayload(String instanceId) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PickupCompletePayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "pickup_complete"));

    public static final StreamCodec<FriendlyByteBuf, PickupCompletePayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, PickupCompletePayload::instanceId,
                    PickupCompletePayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}