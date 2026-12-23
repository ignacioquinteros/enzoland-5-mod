package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// Mensaje genérico y reutilizable: le avisa al servidor "hice tal acción"
// (dash_left, dash_right, parry, ataques, etc.), sin tener que crear un
// payload nuevo por cada una. targetUuid es el UUID (como string) de la
// entidad golpeada por el raycast propio del cliente, o "" si no aplica
// (dash, parry, o un ataque que no conectó con nada).
public record PlayerActionPayload(String action, String targetUuid) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PlayerActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "player_action"));

    public static final StreamCodec<FriendlyByteBuf, PlayerActionPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, PlayerActionPayload::action,
                    ByteBufCodecs.STRING_UTF8, PlayerActionPayload::targetUuid,
                    PlayerActionPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}