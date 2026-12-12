package com.spicesfire.sayitenglish.platform.fabric;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.util.UUID;

import com.spicesfire.sayitenglish.PickupVoice;

import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.PlayerDisconnectedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;

public final class PickupVoicePlugin implements VoicechatPlugin {
	@Override
	public String getPluginId() {
		return "sayitenglish";
	}

	@Override
	public void registerEvents(EventRegistration registration) {
		registration.registerEvent(VoicechatServerStartedEvent.class, event -> register(event.getVoicechat()));
		registration.registerEvent(VoicechatServerStoppedEvent.class, event -> PickupVoice.disconnect());
		registration.registerEvent(PlayerDisconnectedEvent.class, event -> PickupVoice.disconnect(event.getPlayerUuid()));
		registration.registerEvent(MicrophonePacketEvent.class, event -> {
			var sender = event.getSenderConnection();
			if (sender != null && sender.isConnected() && !sender.isDisabled()) {
				PickupVoice.frame(sender.getPlayer().getUuid(), event.getPacket().getOpusEncodedData());
			}
		});
	}

	private static void register(VoicechatServerApi api) {
		PickupVoice.connect(new PickupVoice.Transport() {
			@Override
			public boolean connected(UUID id) {
				var connection = api.getConnectionOf(id);
				return connection != null && connection.isConnected() && !connection.isDisabled();
			}

			@Override
			public PickupVoice.Decoder decoder() {
				var opus = api.createDecoder();
				return new PickupVoice.Decoder() {
					@Override
					public short[] decode(byte[] audio) { return opus.decode(audio); }

					@Override
					public void close() { opus.close(); }
				};
			}
		});
	}
}
*///?}
