package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C dirigido: desbloqueos del codice para UNA categoria (el nombre del enum CodexCategory).
public record CodexUnlockPayload(String category, String mode, String ids, String newIds) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CodexUnlockPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "codex_unlock"));

    public static final StreamCodec<FriendlyByteBuf, CodexUnlockPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, CodexUnlockPayload::category,
                    ByteBufCodecs.STRING_UTF8, CodexUnlockPayload::mode,
                    ByteBufCodecs.STRING_UTF8, CodexUnlockPayload::ids,
                    ByteBufCodecs.STRING_UTF8, CodexUnlockPayload::newIds,
                    CodexUnlockPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}