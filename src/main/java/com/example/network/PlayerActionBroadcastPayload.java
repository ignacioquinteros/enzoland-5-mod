package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// Este viaja al revés que PlayerActionPayload: del SERVIDOR hacia los
// CLIENTES, para avisarles "el jugador con tal UUID hizo tal acción",
// así todos pueden verla reflejada, no solo quien la hizo.
public record PlayerActionBroadcastPayload(String playerUuid, String action) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PlayerActionBroadcastPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "player_action_broadcast"));

    public static final StreamCodec<FriendlyByteBuf, PlayerActionBroadcastPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, PlayerActionBroadcastPayload::playerUuid,
                    ByteBufCodecs.STRING_UTF8, PlayerActionBroadcastPayload::action,
                    PlayerActionBroadcastPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}