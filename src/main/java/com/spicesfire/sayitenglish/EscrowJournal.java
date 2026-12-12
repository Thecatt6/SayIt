package com.spicesfire.sayitenglish;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.zip.CRC32;

/**
 * Versioned, bounded journal for owned item stacks. The Minecraft integration must serialize a
 * complete ItemStack including components into {@link Held#stack}, and must establish an explicit
 * write-ahead/recovery protocol before using this journal for pickup. Merely saving a journal and
 * removing an entity are not atomic Minecraft operations; this class alone does not solve that.
 *
 * <p>On recovery, held stacks should be returned without penalty, never silently discarded.
 */
public final class EscrowJournal {
	private static final int MAGIC = 0x53415949, VERSION = 1;
	private static final int MAX_ENTRIES = 4096, MAX_STACK = 2 * 1024 * 1024, MAX_FILE = 64 * 1024 * 1024;
	private final Path file;

	public record Held(UUID player, long id, String language, byte[] stack) {
		public Held {
			java.util.Objects.requireNonNull(player, "player");
			if (id <= 0 || !Languages.known(language) || stack == null || stack.length == 0 || stack.length > MAX_STACK) {
				throw new IllegalArgumentException("Invalid held stack");
			}
			stack = stack.clone();
		}
		@Override public byte[] stack() { return stack.clone(); }
	}

	public EscrowJournal(Path file) { this.file = file.toAbsolutePath(); }

	public void save(List<Held> entries) throws IOException {
		if (entries.size() > MAX_ENTRIES) throw new IOException("Too many held stacks");
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(bytes)) {
			out.writeInt(MAGIC);
			out.writeInt(VERSION);
			out.writeInt(entries.size());
			var ids = new HashSet<Long>();
			for (Held e : entries) {
				if (!ids.add(e.id())) throw new IOException("Duplicate challenge ID");
				byte[] stack = e.stack();
				if (bytes.size() + stack.length + 1024 > MAX_FILE) throw new IOException("Escrow journal too large");
				out.writeLong(e.player().getMostSignificantBits());
				out.writeLong(e.player().getLeastSignificantBits());
				out.writeLong(e.id());
				out.writeUTF(e.language());
				out.writeInt(stack.length);
				out.write(stack);
			}
		}
		byte[] payload = bytes.toByteArray();
		CRC32 checksum = new CRC32();
		checksum.update(payload);
		Files.createDirectories(file.getParent());
		Path tmp = Files.createTempFile(file.getParent(), "sayit-escrow-", ".tmp");
		try {
			try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(tmp))) {
				out.write(payload);
				out.writeLong(checksum.getValue());
			}
			try {
				Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	/** Refuses corrupt files; the caller must not overwrite one with an empty journal. */
	public List<Held> load() throws IOException {
		if (Files.notExists(file)) return List.of();
		long size = Files.size(file);
		if (size < 20 || size > MAX_FILE) throw new IOException("Invalid escrow journal size");
		byte[] data = Files.readAllBytes(file);
		if (data.length < 20 || data.length > MAX_FILE) throw new IOException("Invalid escrow journal size");
		int payloadLength = data.length - Long.BYTES;
		CRC32 checksum = new CRC32();
		checksum.update(data, 0, payloadLength);
		try (DataInputStream tail = new DataInputStream(new ByteArrayInputStream(data, payloadLength, Long.BYTES))) {
			if (tail.readLong() != checksum.getValue()) throw new IOException("Escrow checksum mismatch");
		}
		try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 0, payloadLength))) {
			if (in.readInt() != MAGIC || in.readInt() != VERSION) throw new IOException("Unknown escrow format");
			int count = in.readInt();
			if (count < 0 || count > MAX_ENTRIES) throw new IOException("Invalid escrow count");
			List<Held> result = new ArrayList<>(count);
			var ids = new HashSet<Long>();
			for (int i = 0; i < count; i++) {
				UUID player = new UUID(in.readLong(), in.readLong());
				long id = in.readLong();
				String language = in.readUTF();
				int length = in.readInt();
				if (length <= 0 || length > MAX_STACK || length > in.available() || !ids.add(id)) {
					throw new IOException("Invalid held stack in escrow journal");
				}
				try {
					result.add(new Held(player, id, language, in.readNBytes(length)));
				} catch (IllegalArgumentException e) {
					throw new IOException("Invalid held stack in escrow journal", e);
				}
			}
			if (in.available() != 0) throw new IOException("Trailing escrow data");
			return List.copyOf(result);
		}
	}
}
