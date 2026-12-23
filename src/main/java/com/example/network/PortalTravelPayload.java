package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// C2S: el jugador eligio viajar de un portal a otro, ambos ya desbloqueados.
public record PortalTravelPayload(String sourcePortalId, String destPortalId) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PortalTravelPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "portal_travel"));

    public static final StreamCodec<FriendlyByteBuf, PortalTravelPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, PortalTravelPayload::sourcePortalId,
                    ByteBufCodecs.STRING_UTF8, PortalTravelPayload::destPortalId,
                    PortalTravelPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}