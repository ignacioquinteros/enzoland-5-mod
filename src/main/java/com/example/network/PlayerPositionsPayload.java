package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C: posicion de TODOS los jugadores conectados, para dibujarlos en el mapa.
// Formato: uuid:nombre:mundo:x:z separados por ";"
public record PlayerPositionsPayload(String data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PlayerPositionsPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "player_positions"));

    public static final StreamCodec<FriendlyByteBuf, PlayerPositionsPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, PlayerPositionsPayload::data,
                    PlayerPositionsPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}