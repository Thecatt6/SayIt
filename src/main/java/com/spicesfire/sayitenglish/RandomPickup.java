package com.spicesfire.sayitenglish;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.util.HashMap;
import java.util.IdentityHashMap;
import java.io.IOException;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;

import com.spicesfire.sayitenglish.platform.Platform;
import com.spicesfire.sayitenglish.speech.PickupSpeech;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

// A claim reserves part of the original ItemEntity. The entity stays in the chunk save while
// the claim is pending, so a restart releases it without replaying an escrow copy.
public final class RandomPickup {
	private static final int MAX_PENDING = 16;
	private static final int PREPARATION_TICKS = 20 * 60;
	private static final Random RANDOM = new Random();
	private static final ItemChallengeQueue<Held> QUEUE = new ItemChallengeQueue<>();
	private static final Map<ItemEntity, Held> HELD = new IdentityHashMap<>();
	private static final Map<ItemEntity, Released> RELEASED = new WeakHashMap<>();
	private static final Map<UUID, Offer> OFFERS = new HashMap<>();
	private static final Map<UUID, PickupUnlocks> UNLOCKS = new HashMap<>();

	private record Held(ItemEntity entity, ItemStack original, int amount, RandomChallengeRules rules) {
		boolean intact() {
			return !entity.isRemoved() && ItemStack.matches(entity.getItem(), original);
		}
	}

	private record Offer(long id, long pendingDeadline, PickupVoice.Target target, PickupVoice.Session voice) { }
	private record Released(UUID player, ItemStack original, int amount) { }

	private RandomPickup() { }

	static void init() {
		Platform p = Platform.I;
		p.clientboundPacket(Packets.PickupOffer.TYPE);
		p.clientboundPacket(Packets.PickupStatus.TYPE);
		p.clientboundPacket(Packets.PickupVoiceOffer.TYPE);
		p.clientboundPacket(Packets.PickupPlan.TYPE);
		p.serverboundPacket(Packets.PickupAnswer.TYPE, RandomPickup::answer);
		PickupAssetMonitoring.init();
		ServerLifecycleEvents.SERVER_STARTED.register(server -> prepareServerAssets(server, RandomAdmin.rules(server)));
		p.onServerTickEnd(RandomPickup::tick);
		p.onLeave(RandomPickup::leave);
		p.onServerStopped(server -> {
			QUEUE.clear();
			OFFERS.clear();
			HELD.clear();
			RELEASED.clear();
			UNLOCKS.clear();
			PickupAssets.update(server, java.util.List.of());
			PickupVoice.clear();
		});
	}

	private static void prepareServerAssets(MinecraftServer server, RandomChallengeRules rules) {
		var folder = Platform.I.configDir().resolve(SayIt.MOD_ID).resolve("models");
		var files = rules.pickupChallenges() && rules.allowServerRecognition()
				? rules.enabledLanguages().stream().map(lang -> PickupAssets.recognition(folder, lang,
						() -> PickupSpeech.find(folder, lang) != null)).toList()
				: java.util.List.<PickupAssets.Asset>of();
		PickupAssets.update(server, files);
	}

	static void rulesUpdated(MinecraftServer server, RandomChallengeRules rules) {
		prepareServerAssets(server, rules);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			sendPlan(player, rules);
		}
	}

	static boolean sendPlan(ServerPlayer player, RandomChallengeRules rules) {
		if (!Platform.I.canSendTo(player, Packets.PickupPlan.TYPE)) {
			return false;
		}
		boolean quiet = ChallengeManager.server(player).isDedicatedServer() || rules.pickupChallenges();
		String languages = rules.pickupChallenges()
				? rules.enabledLanguages().stream().map(Languages.Lang::code).collect(java.util.stream.Collectors.joining(","))
				: "";
		Platform.I.sendToPlayer(player, new Packets.PickupPlan(rules.pickupChallenges(), quiet, languages));
		return quiet;
	}

	static boolean enabled(ServerPlayer player) {
		return configured(player) && PickupRecovery.available(player);
	}

	static boolean configured(ServerPlayer player) {
		return Platform.I.canSendTo(player, Packets.PickupOffer.TYPE)
				&& Platform.I.canSendTo(player, Packets.PickupStatus.TYPE)
				&& RandomAdmin.rules(player).pickupChallenges();
	}

	public static boolean held(ItemEntity entity) {
		return entity.level() instanceof ServerLevel && (PickupRecovery.blocked(entity) || HELD.containsKey(entity));
	}

	// Called at Inventory.add, after vanilla has checked pickup delay and item ownership.
	public static boolean reserve(ItemEntity entity, ServerPlayer player) {
		if (player.isCreative() || player.isSpectator() || !player.isAlive() || !enabled(player)) {
			return false;
		}
		ItemStack item = entity.getItem();
		Released released = RELEASED.get(entity);
		if (released != null && !ItemStack.isSameItemSameComponents(item, released.original())) {
			RELEASED.remove(entity);
			released = null;
		}
		if (released != null && released.player().equals(player.getUUID())) {
			int amount = Math.min(released.amount(), item.getCount());
			int accepted = give(player, entity, amount);
			if (accepted == amount) {
				RELEASED.remove(entity);
			} else {
				RELEASED.put(entity, new Released(released.player(), released.original(), amount - accepted));
			}
			return true;
		}
		int amount = capacity(player.getInventory(), item);
		if (amount == 0) {
			return false;
		}
		RandomChallengeRules rules = RandomAdmin.rules(player);
		if (rules.permanentUnlocks() && unlocked(player, item)) {
			return false;
		}
		var language = rules.chooseLanguage(RANDOM);
		if (language.isEmpty()) {
			return false;
		}
		if (QUEUE.size(player.getUUID()) >= MAX_PENDING) {
			return true;
		}
		hold(entity, player, amount, rules, language.get().code());
		return true;
	}

	static void hold(ItemEntity entity, ServerPlayer player, int amount, RandomChallengeRules rules, String language) {
		Held slot = new Held(entity, entity.getItem().copy(), amount, rules);
		QUEUE.enqueue(player.getUUID(), slot, language);
		HELD.put(entity, slot);
	}

	static int capacity(Inventory inventory, ItemStack item) {
		if (item.isEmpty()) {
			return 0;
		}
		if (item.isDamaged()) {
			return inventory.getFreeSlot() < 0 ? 0 : item.getCount();
		}
		int max = Math.min(item.getMaxStackSize(), inventory.getMaxStackSize());
		int available = space(inventory.getItem(Inventory.SLOT_OFFHAND), item, max, false);
		for (int i = 0; i < Inventory.INVENTORY_SIZE && available < item.getCount(); i++) {
			available += space(inventory.getItem(i), item, max, true);
		}
		return Math.min(item.getCount(), available);
	}

	private static int space(ItemStack slot, ItemStack item, int max, boolean allowEmpty) {
		if (slot.isEmpty()) {
			return allowEmpty ? max : 0;
		}
		return ItemStack.isSameItemSameComponents(slot, item) ? Math.max(0, max - slot.getCount()) : 0;
	}

	private static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			var current = QUEUE.current(id).orElse(null);
			if (current == null) {
				continue;
			}
			if (!player.isAlive() || player.isCreative() || player.isSpectator() || !enabled(player)) {
				cancelAll(player);
				continue;
			}
			Held slot = current.item();
			if (!slot.intact() || player.level() != slot.entity().level()) {
				QUEUE.cancel(id, current.id()).ifPresent(result -> resolve(player, result));
				continue;
			}
			if (RandomAdmin.rules(player).permanentUnlocks() && unlocked(player, slot.original())) {
				QUEUE.cancel(id, current.id()).ifPresent(result -> resolve(player, result));
				continue;
			}
			Offer offer = OFFERS.get(id);
			if (offer == null) {
				notifyPickup(player, current, now);
				continue;
			}
			if (!current.started() && now >= offer.pendingDeadline()) {
				QUEUE.cancel(id, current.id()).ifPresent(result -> resolve(player, result));
				continue;
			}
			if (offer.voice() != null) {
				if (offer.voice().failed() || !RandomAdmin.rules(player).allowServerRecognition()) {
					QUEUE.cancel(id, current.id()).ifPresent(result -> resolve(player, result));
					continue;
				}
				if (offer.voice().ready() && !current.started()) {
					start(player, current.id(), now, slot.rules().seconds());
				}
				if (offer.voice().score() >= slot.rules().passScore()) {
					QUEUE.answer(id, current.id(), now).ifPresent(result -> resolve(player, result));
					continue;
				}
			}
			QUEUE.expire(id, now).ifPresent(result -> resolve(player, result));
		}
	}

	private static void notifyPickup(ServerPlayer player, ItemChallengeQueue.Challenge<Held> current, long now) {
		Held slot = current.item();
		var item = slot.original().getItem();
		var itemId = BuiltInRegistries.ITEM.getKey(item);
		var pickup = new Packets.PickupOffer(current.id(), itemId.toString(), slot.amount(), current.language(),
				slot.rules().seconds(), slot.rules().passScore());
		PickupVoice.Target target = null;
		if (slot.rules().allowServerRecognition() && Platform.I.canSendTo(player, Packets.PickupVoiceOffer.TYPE)) {
			target = PickupVoice.target(player.getUUID(), itemId.getNamespace(), item.getDescriptionId(), current.language());
		}
		OFFERS.put(player.getUUID(), new Offer(current.id(), now + PREPARATION_TICKS, target, null));
		if (target == null) {
			Platform.I.sendToPlayer(player, pickup);
		} else {
			Platform.I.sendToPlayer(player, new Packets.PickupVoiceOffer(pickup, target.text()));
		}
	}

	private static void answer(Packets.PickupAnswer packet, ServerPlayer player) {
		UUID id = player.getUUID();
		Offer offer = OFFERS.get(id);
		var current = QUEUE.current(id).orElse(null);
		if (offer == null || offer.id() != packet.id() || current == null || current.id() != packet.id()) {
			return;
		}
		Held slot = current.item();
		if (!player.isAlive() || player.isSpectator() || player.isCreative() || !enabled(player)
				|| !slot.intact() || player.level() != slot.entity().level()
				|| packet.score() == Packets.PickupAnswer.UNAVAILABLE) {
			QUEUE.cancel(id, packet.id()).ifPresent(result -> resolve(player, result));
			return;
		}
		long now = ChallengeManager.server(player).getTickCount();
		if (offer.voice() != null) {
			return;
		}
		if (packet.score() == Packets.PickupAnswer.USE_SERVER_VOICE && !current.started()
				&& now < offer.pendingDeadline() && offer.target() != null) {
			var voice = RandomAdmin.rules(player).allowServerRecognition()
					? PickupVoice.start(id, offer.target(), slot.rules().passScore()) : null;
			if (voice == null) {
				QUEUE.cancel(id, current.id()).ifPresent(result -> resolve(player, result));
			} else {
				OFFERS.put(id, new Offer(offer.id(), offer.pendingDeadline(), offer.target(), voice));
			}
		} else if (packet.score() == Packets.PickupAnswer.READY && now < offer.pendingDeadline()) {
			start(player, packet.id(), now, slot.rules().seconds());
		} else if (packet.score() >= slot.rules().passScore() && packet.score() <= 100) {
			QUEUE.answer(id, packet.id(), now).ifPresent(result -> resolve(player, result));
		}
	}

	private static void start(ServerPlayer player, long id, long now, int seconds) {
		if (QUEUE.start(player.getUUID(), id, now, seconds * 20L)) {
			sendStatus(player, id, Packets.PickupStatus.STARTED);
		}
	}

	private static void resolve(ServerPlayer player, ItemChallengeQueue.Resolution<Held> result) {
		Held slot = result.item();
		ItemEntity entity = slot.entity();
		HELD.remove(entity);
		Offer offer = OFFERS.get(result.player());
		boolean announced = offer != null && offer.id() == result.id();
		if (announced) {
			closeOffer(result.player());
		}
		int status = Packets.PickupStatus.CANCELLED;
		if (slot.intact()) {
			switch (result.outcome()) {
				case EXPIRED -> {
					consume(entity, slot.amount());
					status = Packets.PickupStatus.EXPIRED;
				}
				case SUCCESS, CANCELLED -> {
					int accepted = 0;
					if (player.isAlive() && !player.isCreative() && !player.isSpectator()
							&& player.level() == entity.level()) {
						accepted = give(player, entity, slot.amount());
					}
					if (accepted < slot.amount()) {
						RELEASED.put(entity, new Released(result.player(), slot.original(), slot.amount() - accepted));
					}
					if (result.outcome() == ItemChallengeQueue.Outcome.SUCCESS) {
						if (RandomAdmin.rules(player).permanentUnlocks()) {
							remember(player, slot.original());
						}
						status = Packets.PickupStatus.PASSED;
					}
				}
			}
		}
		if (announced) {
			sendStatus(player, result.id(), status);
		}
	}

	private static PickupUnlocks unlocks(ServerPlayer player) throws IOException {
		UUID id = player.getUUID();
		PickupUnlocks entries = UNLOCKS.get(id);
		if (entries == null) {
			var file = ChallengeManager.server(player).getWorldPath(LevelResource.ROOT).resolve(SayIt.MOD_ID)
					.resolve("pickup-unlocks").resolve(id + ".txt");
			entries = new PickupUnlocks(file);
			UNLOCKS.put(id, entries);
		}
		return entries;
	}

	private static boolean unlocked(ServerPlayer player, ItemStack stack) {
		try {
			return unlocks(player).knows(ChallengeManager.itemId(stack.getItem()));
		} catch (IOException e) {
			SayIt.LOGGER.debug("Could not read pickup unlocks for {}", player.getUUID(), e);
			return false;
		}
	}

	private static void remember(ServerPlayer player, ItemStack stack) {
		try {
			unlocks(player).learn(ChallengeManager.itemId(stack.getItem()));
		} catch (IOException e) {
			SayIt.LOGGER.warn("Could not save pickup unlock for {}", player.getUUID(), e);
		}
	}

	private static int give(ServerPlayer player, ItemEntity entity, int amount) {
		var item = entity.getItem().getItem();
		int accepted = PickupRecovery.deliver(player, entity, amount).orElse(0);
		if (accepted > 0) {
			player.take(entity, accepted);
			consume(entity, accepted);
			player.awardStat(Stats.ITEM_PICKED_UP.get(item), accepted);
			player.onItemPickup(entity);
		}
		return accepted;
	}

	static void consume(ItemEntity entity, int amount) {
		int remaining = entity.getItem().getCount() - amount;
		if (remaining == 0) {
			entity.discard();
		} else {
			entity.setItem(entity.getItem().copyWithCount(remaining));
		}
	}

	private static void sendStatus(ServerPlayer player, long id, int status) {
		if (Platform.I.canSendTo(player, Packets.PickupStatus.TYPE)) {
			Platform.I.sendToPlayer(player, new Packets.PickupStatus(id, status));
		}
	}

	private static void cancelAll(ServerPlayer player) {
		for (var result : QUEUE.cancelAll(player.getUUID())) {
			resolve(player, result);
		}
	}

	static void leave(ServerPlayer player) {
		// The player save can precede this callback. Release to the world instead of editing their inventory.
		for (var result : QUEUE.cancelAll(player.getUUID())) {
			Held slot = result.item();
			HELD.remove(slot.entity());
			RELEASED.put(slot.entity(), new Released(result.player(), slot.original(), slot.amount()));
		}
		closeOffer(player.getUUID());
		UNLOCKS.remove(player.getUUID());
	}

	public static void playerDied(ServerPlayer player) {
		Offer offer = OFFERS.get(player.getUUID());
		leave(player);
		if (offer != null) {
			sendStatus(player, offer.id(), Packets.PickupStatus.CANCELLED);
		}
	}

	private static void closeOffer(UUID player) {
		Offer offer = OFFERS.remove(player);
		if (offer != null && offer.voice() != null) {
			offer.voice().close();
		}
	}
}
*///?}
