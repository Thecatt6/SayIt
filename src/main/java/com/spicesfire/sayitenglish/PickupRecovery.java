package com.spicesfire.sayitenglish;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

public final class PickupRecovery {
	public static final String RECEIPT = "SayItPickupReceipt";
	public static final String DEBIT = "SayItPickupDebit";

	public interface Recipient {
		String sayItReceipt();
		void sayItReceipt(String receipt);
	}

	public interface Source {
		int sayItDebit();
		void sayItDebit(int amount);
		boolean sayItInspected();
		void sayItInspected(boolean inspected);
	}

	private record State(Path directory, PickupLedger ledger) { }

	private static final WeakHashMap<MinecraftServer, State> WORLDS = new WeakHashMap<>();

	private PickupRecovery() { }

	private static State world(MinecraftServer server) {
		return WORLDS.computeIfAbsent(server, key -> {
			Path directory = key.getWorldPath(LevelResource.ROOT).resolve(SayIt.MOD_ID).resolve("pickup-debits");
			Path playerDirectory = key.getWorldPath(LevelResource.PLAYER_DATA_DIR);
			try {
				return new State(directory, new PickupLedger(directory, (player, token) ->
						readReceipt(playerDirectory, player).equals(token.toString())));
			} catch (IOException e) {
				SayIt.LOGGER.error("Could not load pickup recovery data in {}", directory, e);
				return new State(directory, null);
			}
		});
	}

	private static String readReceipt(Path directory, UUID player) throws IOException {
		Path file = directory.resolve(player + ".dat");
		if (Files.notExists(file)) {
			file = directory.resolve(player + ".dat_old");
		}
		if (Files.notExists(file)) {
			return "";
		}
		try {
			return NbtIo.readCompressed(file, NbtAccounter.create(128L * 1024 * 1024)).getStringOr(RECEIPT, "");
		} catch (RuntimeException e) {
			throw new IOException("Cannot read pickup receipt in " + file, e);
		}
	}

	public static boolean preferPlayerFile(ServerPlayer player) {
		MinecraftServer server = ChallengeManager.server(player);
		if (!server.isSingleplayerOwner(player.getGameProfile())) {
			return false;
		}
		try {
			return !readReceipt(server.getWorldPath(LevelResource.PLAYER_DATA_DIR), player.getUUID()).isEmpty();
		} catch (IOException e) {
			SayIt.LOGGER.error("Could not inspect pickup receipt for {}", player.getUUID(), e);
			return false;
		}
	}

	public static boolean blocked(ItemEntity entity) {
		if (!(entity.level() instanceof ServerLevel level) || entity.isRemoved()) {
			return entity.isRemoved();
		}
		Source source = (Source) entity;
		if (source.sayItInspected()) {
			return false;
		}
		State state = world(level.getServer());
		if (state.ledger() == null) {
			return source.sayItDebit() != 0 || !Files.notExists(state.directory().resolve(entity.getUUID() + ".debit"));
		}
		try {
			int expected = state.ledger().debit(entity.getUUID());
			int missing = expected - source.sayItDebit();
			if (missing < 0) {
				return true;
			}
			if (missing > 0) {
				RandomPickup.consume(entity, Math.min(missing, entity.getItem().getCount()));
				source.sayItDebit(expected);
			}
			source.sayItInspected(true);
			return entity.isRemoved();
		} catch (IOException e) {
			SayIt.LOGGER.debug("Pickup recovery is waiting for {}", entity.getUUID(), e);
			return true;
		}
	}

	static boolean available(ServerPlayer player) {
		return world(ChallengeManager.server(player)).ledger() != null;
	}

	static Optional<Integer> deliver(ServerPlayer player, ItemEntity entity, int amount) {
		MinecraftServer server = ChallengeManager.server(player);
		PickupLedger ledger = world(server).ledger();
		if (ledger == null || blocked(entity)) {
			return Optional.empty();
		}
		var inventory = player.getInventory();
		ItemStack[] before = new ItemStack[inventory.getContainerSize()];
		for (int i = 0; i < before.length; i++) {
			before[i] = inventory.getItem(i).copy();
		}
		var receiver = (Recipient) player;
		String oldReceipt = receiver.sayItReceipt();
		UUID token = UUID.randomUUID();
		ItemStack delivered = entity.getItem().copyWithCount(amount);
		int accepted;
		try {
			inventory.add(delivered);
			accepted = amount - delivered.getCount();
			if (accepted == 0) {
				return Optional.of(0);
			}
			ledger.prepare(entity.getUUID(), player.getUUID(), token, accepted);
			receiver.sayItReceipt(token.toString());
			CompoundTag data = player.saveWithoutId(new CompoundTag());
			data.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
			Path path = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getUUID() + ".dat");
			PickupLedger.replace(path, file -> NbtIo.writeCompressed(data, file));
		} catch (IOException | RuntimeException e) {
			receiver.sayItReceipt(oldReceipt);
			for (int i = 0; i < before.length; i++) {
				if (!ItemStack.matches(before[i], inventory.getItem(i))) {
					inventory.setItem(i, before[i]);
				}
			}
			SayIt.LOGGER.warn("Could not persist pickup for {}", player.getUUID(), e);
			return Optional.empty();
		}

		Source source = (Source) entity;
		int nextDebit = source.sayItDebit() + accepted;
		try {
			nextDebit = ledger.commit(entity.getUUID(), token);
		} catch (IOException e) {
			// The receipt is already durable. A retry or restart finalizes the prepared debit.
			SayIt.LOGGER.warn("Pickup was delivered but its debit needs recovery for {}", entity.getUUID(), e);
		}
		source.sayItDebit(nextDebit);
		return Optional.of(accepted);
	}
}
*///?}
