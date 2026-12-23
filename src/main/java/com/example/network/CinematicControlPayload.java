package com.example.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor -> cliente: "play" (id, cuenta atras en ticks, UUIDs de los participantes) o "stop". */
public record CinematicControlPayload(String action, String id, int delayTicks, String viewers) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CinematicControlPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "cinematic_control"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CinematicControlPayload> CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, CinematicControlPayload::action,
                    ByteBufCodecs.STRING_UTF8, CinematicControlPayload::id,
                    ByteBufCodecs.VAR_INT, CinematicControlPayload::delayTicks,
                    ByteBufCodecs.STRING_UTF8, CinematicControlPayload::viewers,
                    CinematicControlPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
