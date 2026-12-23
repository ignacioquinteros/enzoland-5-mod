package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C: la imagen de terreno de una zona (indices de color en base64, "AxB" de tamaño).
public record ZoneTerrainPayload(String zoneId, String size, String base64Data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ZoneTerrainPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "zone_terrain"));

    public static final StreamCodec<FriendlyByteBuf, ZoneTerrainPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, ZoneTerrainPayload::zoneId,
                    ByteBufCodecs.STRING_UTF8, ZoneTerrainPayload::size,
                    ByteBufCodecs.STRING_UTF8, ZoneTerrainPayload::base64Data,
                    ZoneTerrainPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}