package com.example.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// S2C: sincroniza TODAS las instancias de pickup colocadas y quien ya agarro cada una.
// Formato de "data": instancias separadas por ";", cada una:
//   id:itemDefId:world:x:y:z:uuid1,uuid2,uuid3
public record PickupSyncPayload(String data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PickupSyncPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "pickup_sync"));

    public static final StreamCodec<FriendlyByteBuf, PickupSyncPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, PickupSyncPayload::data,
                    PickupSyncPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}