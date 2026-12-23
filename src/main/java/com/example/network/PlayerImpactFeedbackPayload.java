package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C dirigido: el servidor le avisa a UN jugador especifico (no a todos,
// a diferencia de PlayerActionBroadcastPayload) que su parry/ataque
// conecto, para que dispare el efecto de camara correspondiente.
public record PlayerImpactFeedbackPayload(String impactType) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PlayerImpactFeedbackPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "impact_feedback"));

    public static final StreamCodec<FriendlyByteBuf, PlayerImpactFeedbackPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, PlayerImpactFeedbackPayload::impactType,
                    PlayerImpactFeedbackPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}