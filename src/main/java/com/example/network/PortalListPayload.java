package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C dirigido: todos los portales, con un flag de si ESTE jugador ya lo desbloqueo.
// Formato: id:mundo:x:y:z:yaw:0o1 separados por ";"
public record PortalListPayload(String data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PortalListPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "portal_list"));

    public static final StreamCodec<FriendlyByteBuf, PortalListPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, PortalListPayload::data,
                    PortalListPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}