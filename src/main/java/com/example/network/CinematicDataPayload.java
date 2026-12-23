package com.example.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor -> cliente: una parte del JSON de una cinematica (se manda en pedazos por el limite de tamano de los mensajes). */
public record CinematicDataPayload(String id, int index, int total, String chunk) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CinematicDataPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "cinematic_data"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CinematicDataPayload> CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, CinematicDataPayload::id,
                    ByteBufCodecs.VAR_INT, CinematicDataPayload::index,
                    ByteBufCodecs.VAR_INT, CinematicDataPayload::total,
                    ByteBufCodecs.STRING_UTF8, CinematicDataPayload::chunk,
                    CinematicDataPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
