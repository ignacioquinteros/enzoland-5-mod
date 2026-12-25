package com.example.client.cart;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor -> cliente: "uuid,modelo,animacion;..." de cada carreta. */
public record CartSyncPayload(String data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<CartSyncPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "carts"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CartSyncPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, CartSyncPayload::data, CartSyncPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}