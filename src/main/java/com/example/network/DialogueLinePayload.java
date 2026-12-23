package com.example.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Servidor -> cliente: una linea de dialogo (quien habla, texto, duracion). Texto vacio o duracion 0 = ocultar subtitulos. */
public record DialogueLinePayload(String speaker, String text, int durationTicks) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<DialogueLinePayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("enzoland5", "dialogue_line"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DialogueLinePayload> CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.STRING_UTF8, DialogueLinePayload::speaker,
                    ByteBufCodecs.STRING_UTF8, DialogueLinePayload::text,
                    ByteBufCodecs.VAR_INT, DialogueLinePayload::durationTicks,
                    DialogueLinePayload::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
