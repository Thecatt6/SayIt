package com.spicesfire.sayitenglish;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;

import com.spicesfire.sayitenglish.platform.Platform;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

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

	private record Held(ItemEntity entity, ItemStack original, int amount, RandomChallengeRules rules) {
		boolean intact() {
			return !entity.isRemoved() && ItemStack.matches(entity.getItem(), original);
		}
	}

	private record Offer(long id, long pendingDeadline) { }
	private record Released(UUID player, ItemStack original, int amount) { }

	private RandomPickup() { }

	static void init() {
		Platform p = Platform.I;
		p.clientboundPacket(Packets.PickupOffer.TYPE);
		p.clientboundPacket(Packets.PickupStatus.TYPE);
		p.serverboundPacket(Packets.PickupAnswer.TYPE, RandomPickup::answer);
		p.onServerTickEnd(RandomPickup::tick);
		p.onLeave(RandomPickup::leave);
		p.onServerStopped(server -> {
			QUEUE.clear();
			OFFERS.clear();
			HELD.clear();
			RELEASED.clear();
		});
	}

	static boolean enabled(ServerPlayer player) {
		return Platform.I.canSendTo(player, Packets.PickupOffer.TYPE)
				&& Platform.I.canSendTo(player, Packets.PickupStatus.TYPE)
				&& PickupRecovery.available(player)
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
			Offer offer = OFFERS.get(id);
			if (offer == null) {
				OFFERS.put(id, new Offer(current.id(), now + PREPARATION_TICKS));
				Platform.I.sendToPlayer(player, new Packets.PickupOffer(current.id(),
						ChallengeManager.itemId(slot.original().getItem()), slot.amount(), current.language(),
						slot.rules().seconds(), slot.rules().passScore()));
			} else if (!current.started() && now >= offer.pendingDeadline()) {
				QUEUE.cancel(id, current.id()).ifPresent(result -> resolve(player, result));
			} else {
				QUEUE.expire(id, now).ifPresent(result -> resolve(player, result));
			}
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
		if (packet.score() == Packets.PickupAnswer.READY && now < offer.pendingDeadline()) {
			if (QUEUE.start(id, packet.id(), now, slot.rules().seconds() * 20L)) {
				sendStatus(player, packet.id(), Packets.PickupStatus.STARTED);
			}
		} else if (packet.score() >= slot.rules().passScore() && packet.score() <= 100) {
			QUEUE.answer(id, packet.id(), now).ifPresent(result -> resolve(player, result));
		}
	}

	private static void resolve(ServerPlayer player, ItemChallengeQueue.Resolution<Held> result) {
		Held slot = result.item();
		ItemEntity entity = slot.entity();
		HELD.remove(entity);
		Offer offer = OFFERS.get(result.player());
		boolean announced = offer != null && offer.id() == result.id();
		if (announced) {
			OFFERS.remove(result.player());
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
						status = Packets.PickupStatus.PASSED;
					}
				}
			}
		}
		if (announced) {
			sendStatus(player, result.id(), status);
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
		OFFERS.remove(player.getUUID());
	}
}
*///?}
