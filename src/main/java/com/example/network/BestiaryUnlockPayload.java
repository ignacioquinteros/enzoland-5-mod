package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C dirigido: el servidor le avisa a UN jugador sobre su bestiario.
// mode = "add"  -> ids trae las entradas nuevas (separadas por comas)
// mode = "sync" -> ids trae la lista COMPLETA desbloqueada; newIds las que siguen sin ver
public record BestiaryUnlockPayload(String mode, String ids, String newIds) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<BestiaryUnlockPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "bestiary_unlock"));

    public static final StreamCodec<FriendlyByteBuf, BestiaryUnlockPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, BestiaryUnlockPayload::mode,
                    ByteBufCodecs.STRING_UTF8, BestiaryUnlockPayload::ids,
                    ByteBufCodecs.STRING_UTF8, BestiaryUnlockPayload::newIds,
                    BestiaryUnlockPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}