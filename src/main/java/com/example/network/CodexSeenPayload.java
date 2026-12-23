package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// C2S: el jugador vio una entrada nueva del codice, en una categoria dada.
public record CodexSeenPayload(String category, String id) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CodexSeenPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "codex_seen"));

    public static final StreamCodec<FriendlyByteBuf, CodexSeenPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, CodexSeenPayload::category,
                    ByteBufCodecs.STRING_UTF8, CodexSeenPayload::id,
                    CodexSeenPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}