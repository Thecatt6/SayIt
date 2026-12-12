package com.spicesfire.sayitenglish;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.CRC32C;

/** Write-ahead debit log. The matching token in a saved player inventory decides an interrupted transfer. */
final class PickupLedger {
	private static final int MAGIC_V1 = 0x53504C31;
	private static final int MAGIC = 0x53504C32;

	@FunctionalInterface
	interface Receipt {
		boolean saved(UUID player, UUID token) throws IOException;
	}

	@FunctionalInterface
	interface FileWriter {
		void write(Path path) throws IOException;
	}

	private record Pending(UUID player, UUID token, int amount) { }
	private record Debit(int amount, Pending pending) { }

	private final Path directory;
	private final Receipt receipts;
	private final Map<UUID, Debit> debits = new HashMap<>();
	private final Map<UUID, UUID> pendingByPlayer = new HashMap<>();

	PickupLedger(Path directory, Receipt receipts) throws IOException {
		this.directory = directory;
		this.receipts = receipts;
		if (Files.notExists(directory)) {
			return;
		}
		try (var files = Files.newDirectoryStream(directory, "*.debit")) {
			for (Path file : files) {
				String name = file.getFileName().toString();
				UUID source = UUID.fromString(name.substring(0, name.length() - ".debit".length()));
				Debit debit = read(file);
				debits.put(source, debit);
				if (debit.pending() != null && pendingByPlayer.putIfAbsent(debit.pending().player(), source) != null) {
					throw new IOException("Multiple unresolved transfers for one player");
				}
			}
		} catch (IllegalArgumentException e) {
			throw new IOException("Invalid pickup ledger entry", e);
		}
	}

	int debit(UUID source) throws IOException {
		Debit entry = debits.get(source);
		if (entry == null) {
			return 0;
		}
		Pending pending = entry.pending();
		if (pending != null) {
			int committed = receipts.saved(pending.player(), pending.token()) ? pending.amount() : 0;
			finish(source, entry, committed);
			return entry.amount() + committed;
		}
		return entry.amount();
	}

	void prepare(UUID source, UUID player, UUID token, int amount) throws IOException {
		if (amount <= 0) {
			throw new IllegalArgumentException("Invalid pickup amount");
		}
		UUID previous = pendingByPlayer.get(player);
		if (previous != null) {
			debit(previous);
		}
		int prior = debit(source);
		if (prior > Integer.MAX_VALUE - amount) {
			throw new IOException("Pickup ledger amount overflow");
		}
		Debit next = new Debit(prior, new Pending(player, token, amount));
		write(source, next);
		debits.put(source, next);
		pendingByPlayer.put(player, source);
	}

	int commit(UUID source, UUID token) throws IOException {
		Debit debit = debits.get(source);
		if (debit == null || debit.pending() == null || !debit.pending().token().equals(token)) {
			throw new IllegalStateException("Mismatched pickup transfer");
		}
		int amount = debit.pending().amount();
		finish(source, debit, amount);
		return debit.amount() + amount;
	}

	private void finish(UUID source, Debit debit, int committed) throws IOException {
		Debit next = new Debit(debit.amount() + committed, null);
		write(source, next);
		debits.put(source, next);
		pendingByPlayer.remove(debit.pending().player(), source);
	}

	private static Debit read(Path file) throws IOException {
		if (Files.size(file) > 49) {
			throw new IOException("Oversized pickup ledger file " + file);
		}
		byte[] data = Files.readAllBytes(file);
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
			int version = in.readInt();
			if (version != MAGIC && version != MAGIC_V1) {
				throw new IOException("Unsupported pickup ledger file " + file);
			}
			int total = in.readInt();
			Pending pending = in.readBoolean() ? new Pending(readUuid(in), readUuid(in), in.readInt()) : null;
			if (version == MAGIC) {
				int checksum = in.readInt();
				if (checksum != checksum(data, data.length - Integer.BYTES)) {
					throw new IOException("Pickup ledger checksum mismatch in " + file);
				}
			}
			if (total < 0 || (pending != null && (pending.amount() <= 0 || total > Integer.MAX_VALUE - pending.amount()))
					|| in.read() != -1) {
				throw new IOException("Malformed pickup ledger file " + file);
			}
			return new Debit(total, pending);
		}
	}

	private void write(UUID source, Debit debit) throws IOException {
		replace(directory.resolve(source + ".debit"), path -> {
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			try (DataOutputStream out = new DataOutputStream(bytes)) {
				out.writeInt(MAGIC);
				out.writeInt(debit.amount());
				Pending pending = debit.pending();
				out.writeBoolean(pending != null);
				if (pending != null) {
					writeUuid(out, pending.player());
					writeUuid(out, pending.token());
					out.writeInt(pending.amount());
				}
				out.writeInt(checksum(bytes.toByteArray(), bytes.size()));
			}
			Files.write(path, bytes.toByteArray());
		});
	}

	private static int checksum(byte[] bytes, int length) {
		CRC32C crc = new CRC32C();
		crc.update(bytes, 0, length);
		return (int) crc.getValue();
	}

	static void replace(Path destination, FileWriter writer) throws IOException {
		Path directory = destination.getParent();
		Files.createDirectories(directory);
		Path temporary = Files.createTempFile(directory, "sayit-pickup-", ".tmp");
		boolean moved = false;
		try {
			writer.write(temporary);
			try (FileChannel file = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
				file.force(true);
			}
			Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			moved = true;
		} finally {
			if (!moved) {
				Files.deleteIfExists(temporary);
			}
		}
		// Directory fsync is available on common Linux filesystems but is not portable to Windows.
		try (FileChannel parent = FileChannel.open(directory, StandardOpenOption.READ)) {
			parent.force(true);
		} catch (IOException | UnsupportedOperationException ignored) {
			// The file itself was forced before the atomic replacement.
		}
	}

	private static UUID readUuid(DataInputStream in) throws IOException {
		return new UUID(in.readLong(), in.readLong());
	}

	private static void writeUuid(DataOutputStream out, UUID value) throws IOException {
		out.writeLong(value.getMostSignificantBits());
		out.writeLong(value.getLeastSignificantBits());
	}
}
