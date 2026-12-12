package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class EscrowJournalTest {
	public static void main(String[] args) throws Exception {
		var dir = Files.createTempDirectory("sayit-escrow-test-");
		var file = dir.resolve("escrow.dat");
		var journal = new EscrowJournal(file);
		try {
			assert journal.load().isEmpty();
			byte[] stack = {1, 2, 3, 4};
			UUID player = UUID.randomUUID();
			var item = new EscrowJournal.Held(player, 17, "ja", stack);
			stack[0] = 9;
			journal.save(List.of(item));
			var restored = journal.load().get(0);
			assert restored.player().equals(player) && restored.id() == 17 && restored.language().equals("ja");
			assert Arrays.equals(restored.stack(), new byte[] {1, 2, 3, 4});
			var mutable = restored.stack();
			mutable[0] = 9;
			assert restored.stack()[0] == 1;
			try {
				journal.save(List.of(item, item));
				throw new AssertionError("Duplicate ID accepted");
			} catch (IOException expected) {
				assert journal.load().size() == 1;
			}
			byte[] broken = Files.readAllBytes(file);
			broken[12] ^= 1;
			Files.write(file, broken);
			try {
				journal.load();
				throw new AssertionError("Corrupt data accepted");
			} catch (IOException expected) {
				assert Arrays.equals(Files.readAllBytes(file), broken);
			}
			System.out.println("EscrowJournal tests passed");
		} finally {
			Files.deleteIfExists(file);
			Files.deleteIfExists(dir);
		}
	}
}
