package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C: un jugador agarro una instancia de pickup. Se manda a TODOS para actualizar el roster de cabezas.
public record PickupCollectedPayload(String instanceId, String playerUuid) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PickupCollectedPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "pickup_collected"));

    public static final StreamCodec<FriendlyByteBuf, PickupCollectedPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, PickupCollectedPayload::instanceId,
                    ByteBufCodecs.STRING_UTF8, PickupCollectedPayload::playerUuid,
                    PickupCollectedPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}