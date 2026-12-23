package com.example;

import com.example.network.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

public class Enzoland5MOD implements ModInitializer {
	@Override
	public void onInitialize() {
		PayloadTypeRegistry.playC2S().register(TestPayload.TYPE, TestPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(PlayerActionPayload.TYPE, PlayerActionPayload.STREAM_CODEC);
		// Este es S2C (servidor -> cliente), a diferencia de los dos de arriba.
		PayloadTypeRegistry.playS2C().register(PlayerActionBroadcastPayload.TYPE, PlayerActionBroadcastPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(PlayerImpactFeedbackPayload.TYPE, PlayerImpactFeedbackPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(BestiaryUnlockPayload.TYPE, BestiaryUnlockPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(BestiarySeenPayload.TYPE, BestiarySeenPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(CodexSeenPayload.TYPE, CodexSeenPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(CodexUnlockPayload.TYPE, CodexUnlockPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(PickupCompletePayload.TYPE, PickupCompletePayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(PickupSyncPayload.TYPE, PickupSyncPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(PickupCollectedPayload.TYPE, PickupCollectedPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ZoneDiscoveredPayload.TYPE, ZoneDiscoveredPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ZoneEnteredPayload.TYPE, ZoneEnteredPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(PlayerPositionsPayload.TYPE, PlayerPositionsPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ZoneListPayload.TYPE, ZoneListPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(ZoneTerrainPayload.TYPE, ZoneTerrainPayload.STREAM_CODEC);
		PayloadTypeRegistry.playC2S().register(PortalTravelPayload.TYPE, PortalTravelPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(PortalListPayload.TYPE, PortalListPayload.STREAM_CODEC);
		PayloadTypeRegistry.playS2C().register(NpcListPayload.TYPE, NpcListPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(DialogueLinePayload.TYPE, DialogueLinePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(CinematicDataPayload.TYPE, CinematicDataPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(CinematicControlPayload.TYPE, CinematicControlPayload.CODEC);
	}
}