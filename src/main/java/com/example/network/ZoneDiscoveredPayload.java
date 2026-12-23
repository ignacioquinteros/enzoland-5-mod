package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C dirigido: el jugador acaba de descubrir una zona (entro a su area por primera vez).
public record ZoneDiscoveredPayload(String zoneId) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ZoneDiscoveredPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "zone_discovered"));

    public static final StreamCodec<FriendlyByteBuf, ZoneDiscoveredPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, ZoneDiscoveredPayload::zoneId,
                    ZoneDiscoveredPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}