package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.PickupAssets;

final class PickupClientAssets {
	private static final Object CLIENT = new Object();
	private static Packets.PickupPlan plan;

	private PickupClientAssets() { }

	static boolean active() {
		return plan != null && plan.active();
	}

	static boolean quietJoin() {
		return plan != null && plan.quietJoin();
	}

	static void receive(Packets.PickupPlan next) {
		if (next.equals(plan)) {
			return;
		}
		if (next.quietJoin() && !quietJoin()) {
			ChallengeSession.askLanguage = false;
			DownloadAsk.reset();
		}
		plan = next;
		if (!active()) {
			PickupAssets.update(CLIENT, List.of());
			return;
		}
		var languages = Arrays.stream(next.languages().split(","))
				.filter(Languages::known).map(Languages::of).filter(Languages.Lang::offline).distinct().toList();
		var files = new ArrayList<PickupAssets.Asset>();
		for (var language : languages) {
			files.add(PickupAssets.recognition(ModelStore.folder(), language, () -> ModelStore.installed(language)));
		}
		for (var language : languages) {
			var voice = Piper.pickupAsset(language.code());
			if (voice != null) {
				files.add(voice);
			}
		}
		PickupAssets.update(CLIENT, files);
	}

	static void leave() {
		plan = null;
		PickupAssets.update(CLIENT, List.of());
	}
}
