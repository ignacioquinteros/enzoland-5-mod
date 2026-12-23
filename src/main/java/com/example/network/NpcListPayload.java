package com.example.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor -> cliente: lista de NPCs ("uuid:id:tipo:interactuable;..."). Mismo patron que PortalListPayload. */
public record NpcListPayload(String data) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<NpcListPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "npc_list"));

    public static final StreamCodec<RegistryFriendlyByteBuf, NpcListPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, NpcListPayload::data, NpcListPayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
