package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// C2S: el jugador vio una entrada nueva del bestiario; el plugin la deja de marcar como "nueva".
public record BestiarySeenPayload(String id) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<BestiarySeenPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "bestiary_seen"));

    public static final StreamCodec<FriendlyByteBuf, BestiarySeenPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, BestiarySeenPayload::id,
                    BestiarySeenPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}