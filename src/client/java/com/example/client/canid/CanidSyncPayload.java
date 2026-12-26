package com.example.client.canid;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor -> cliente: "uuid,nivel,animacion;..." de cada Canid. */
public record CanidSyncPayload(String data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CanidSyncPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "canids"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CanidSyncPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, CanidSyncPayload::data, CanidSyncPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}