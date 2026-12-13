package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.PickupAssetStatus;
import com.spicesfire.sayitenglish.PickupAssets;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.client.Minecraft;

final class PickupClientAssets {
	private static final Object CLIENT = new Object();
	private static Packets.PickupPlan plan;
	private static List<Assets> selected = List.of();
	private static List<PickupAssetStatus.Language> lastReport = List.of();
	private static int poll, heartbeat;
	private static boolean checking;

	private record Assets(String code, PickupAssets.Asset model, PickupAssets.Asset voice) {
		PickupAssetStatus.Language status() {
			return new PickupAssetStatus.Language(code, PickupAssets.status(model), PickupAssets.status(voice));
		}
	}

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
		selected = next.active() ? Arrays.stream(next.languages().split(","))
				.filter(Languages::known).map(Languages::of).filter(Languages.Lang::offline).distinct()
				.map(language -> new Assets(language.code(),
						PickupAssets.recognition(ModelStore.folder(), language, () -> ModelStore.installed(language)),
						Piper.pickupAsset(language.code()))).toList() : List.of();
		poll = heartbeat = 0;
		var files = new ArrayList<PickupAssets.Asset>();
		for (var language : selected) {
			files.add(language.model());
		}
		for (var language : selected) {
			if (language.voice() != null) {
				files.add(language.voice());
			}
		}
		PickupAssets.update(CLIENT, files);
	}

	static void tick(Minecraft mc) {
		if (selected.isEmpty() || !ClientPlatform.I.serverHasChannel(Packets.PickupAssetReport.TYPE)) {
			return;
		}
		heartbeat--;
		if (checking || poll-- > 0) {
			return;
		}
		poll = 39;
		checking = true;
		var current = selected;
		CompletableFuture.supplyAsync(() -> current.stream().map(Assets::status).toList())
				.whenComplete((files, failure) -> mc.execute(() -> {
					checking = false;
					if (failure == null && current == selected
							&& ClientPlatform.I.serverHasChannel(Packets.PickupAssetReport.TYPE)
							&& (heartbeat <= 0 || !files.equals(lastReport))) {
						ClientPlatform.I.sendToServer(new Packets.PickupAssetReport(files));
						lastReport = files;
						heartbeat = 100;
					}
				}));
	}

	static void leave() {
		plan = null;
		selected = List.of();
		lastReport = List.of();
		PickupAssets.update(CLIENT, List.of());
	}
}
