package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C: la lista completa de zonas definidas (para poder dibujarlas en el mapa en su posicion real).
// Formato: id:mundo:minX:minZ:maxX:maxZ separados por ";"
public record ZoneListPayload(String data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ZoneListPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "zone_list"));

    public static final StreamCodec<FriendlyByteBuf, ZoneListPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, ZoneListPayload::data,
                    ZoneListPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}