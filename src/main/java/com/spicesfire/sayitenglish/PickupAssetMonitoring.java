package com.spicesfire.sayitenglish;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.spicesfire.sayitenglish.platform.Platform;

import net.minecraft.server.level.ServerPlayer;

// Temporary reports from online clients, visible only to authorized operators.
final class PickupAssetMonitoring {
	private static final int REPORT_INTERVAL = 20;
	private static final int QUERY_INTERVAL = 8;
	private static final int REPORT_LIFETIME = 20 * 20;
	private static final Map<UUID, Report> REPORTS = new HashMap<>();
	private static final Map<UUID, Integer> QUERIES = new HashMap<>();
	private static final PickupAssetStatus UNKNOWN = PickupAssetStatus.of(PickupAssetStatus.Stage.UNKNOWN);

	private record Report(int tick, Map<String, PickupAssetStatus.Language> files) { }

	private PickupAssetMonitoring() { }

	static void init() {
		Platform platform = Platform.I;
		platform.clientboundPacket(Packets.PickupAssetView.TYPE);
		platform.serverboundPacket(Packets.PickupAssetReport.TYPE, PickupAssetMonitoring::report);
		platform.serverboundPacket(Packets.PickupAssetQuery.TYPE, PickupAssetMonitoring::query);
		platform.onLeave(player -> {
			REPORTS.remove(player.getUUID());
			QUERIES.remove(player.getUUID());
		});
		platform.onServerStopped(server -> {
			REPORTS.clear();
			QUERIES.clear();
		});
	}

	private static void report(Packets.PickupAssetReport packet, ServerPlayer player) {
		var rules = RandomAdmin.rules(player);
		if (!rules.pickupChallenges()) {
			return;
		}
		int tick = ChallengeManager.server(player).getTickCount();
		UUID id = player.getUUID();
		Report prior = REPORTS.get(id);
		if (prior != null && tick - prior.tick() < REPORT_INTERVAL) {
			return;
		}
		Map<String, PickupAssetStatus.Language> files = new HashMap<>();
		for (var language : packet.languages()) {
			if (Languages.known(language.code()) && !rules.disabledLanguages().contains(language.code())) {
				files.put(language.code(), language);
			}
		}
		REPORTS.put(id, new Report(tick, Map.copyOf(files)));
	}

	private static void query(Packets.PickupAssetQuery packet, ServerPlayer viewer) {
		var server = ChallengeManager.server(viewer);
		int tick = server.getTickCount();
		UUID id = viewer.getUUID();
		Integer last = QUERIES.get(id);
		if (!Platform.I.canSendTo(viewer, Packets.PickupAssetView.TYPE) || (last != null && tick - last < QUERY_INTERVAL)) {
			return;
		}
		QUERIES.put(id, tick);
		if (!SayIt.gamemaster(viewer.createCommandSourceStack())) {
			reply(viewer, packet, 0, 0, "", Packets.PickupAssetView.DENIED, List.of());
			return;
		}

		String search = packet.search().trim().toLowerCase(Locale.ROOT);
		var online = server.getPlayerList().getPlayers().stream()
				.filter(player -> player.getGameProfile().getName().toLowerCase(Locale.ROOT).contains(search))
				.sorted(Comparator.comparing(player -> player.getGameProfile().getName(), String.CASE_INSENSITIVE_ORDER))
				.toList();
		if (online.isEmpty()) {
			reply(viewer, packet, 0, 0, "", Packets.PickupAssetView.NO_MATCH, List.of());
			return;
		}

		int index = Math.max(0, Math.min(online.size() - 1, packet.playerIndex()));
		ServerPlayer target = online.get(index);
		String name = target.getGameProfile().getName();
		var rules = RandomAdmin.rules(viewer);
		int state;
		List<PickupAssetStatus.Language> files = List.of();
		Report report = REPORTS.get(target.getUUID());
		if (!rules.pickupChallenges() || rules.enabledLanguages().isEmpty()) {
			state = Packets.PickupAssetView.INACTIVE;
		} else if (!Platform.I.canSendTo(target, Packets.PickupAssetView.TYPE)) {
			state = Packets.PickupAssetView.OLD_CLIENT;
		} else if (report == null || tick - report.tick() > REPORT_LIFETIME) {
			state = Packets.PickupAssetView.WAITING;
		} else {
			state = Packets.PickupAssetView.REPORTED;
			files = rules.enabledLanguages().stream().map(language -> report.files().getOrDefault(language.code(),
					new PickupAssetStatus.Language(language.code(), UNKNOWN, UNKNOWN))).toList();
		}
		reply(viewer, packet, index, online.size(), name, state, files);
	}

	private static void reply(ServerPlayer viewer, Packets.PickupAssetQuery packet, int index, int count, String name,
			int state, List<PickupAssetStatus.Language> files) {
		Platform.I.sendToPlayer(viewer, new Packets.PickupAssetView(packet.request(), index, count, name, state, files));
	}
}
*///?}
