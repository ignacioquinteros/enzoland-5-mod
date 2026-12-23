package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C dirigido: el jugador volvio a entrar a una zona que YA tenia descubierta.
public record ZoneEnteredPayload(String zoneId) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ZoneEnteredPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "zone_entered"));

    public static final StreamCodec<FriendlyByteBuf, ZoneEnteredPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, ZoneEnteredPayload::zoneId,
                    ZoneEnteredPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}