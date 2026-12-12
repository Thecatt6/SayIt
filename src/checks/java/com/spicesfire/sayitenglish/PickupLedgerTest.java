package com.spicesfire.sayitenglish;

import java.nio.file.Files;
import java.util.Comparator;
import java.util.HashMap;
import java.util.UUID;

public final class PickupLedgerTest {
	public static void main(String[] args) throws Exception {
		var root = Files.createTempDirectory("sayit-debit-test-");
		var savedReceipts = new HashMap<UUID, UUID>();
		PickupLedger.Receipt lookup = (player, token) -> token.equals(savedReceipts.get(player));
		UUID player = UUID.randomUUID(), entity = UUID.randomUUID(), secondEntity = UUID.randomUUID();
		UUID abandoned = UUID.randomUUID(), delivered = UUID.randomUUID(), second = UUID.randomUUID();
		try {
			var ledger = new PickupLedger(root, lookup);
			ledger.prepare(entity, player, abandoned, 2);
			ledger = new PickupLedger(root, lookup);
			assert ledger.debit(entity) == 0 : "crash before player save keeps the source whole";

			ledger.prepare(entity, player, delivered, 2);
			savedReceipts.put(player, delivered);
			ledger = new PickupLedger(root, lookup);
			assert ledger.debit(entity) == 2 : "crash after player save debits the stale source";
			assert ledger.debit(entity) == 2 : "replaying a finalized debit is idempotent";

			ledger.prepare(entity, player, second, 3);
			savedReceipts.put(player, second);
			UUID next = UUID.randomUUID();
			ledger = new PickupLedger(root, lookup);
			ledger.prepare(secondEntity, player, next, 1);
			savedReceipts.put(player, next);
			assert ledger.commit(secondEntity, next) == 1;
			ledger = new PickupLedger(root, lookup);
			assert ledger.debit(entity) == 5 : "previous receipt is finalized before writing a new receipt";
			assert ledger.debit(secondEntity) == 1;
			var file = root.resolve(entity + ".debit");
			byte[] corrupt = Files.readAllBytes(file);
			corrupt[7] ^= 1;
			Files.write(file, corrupt);
			try {
				new PickupLedger(root, lookup);
				throw new AssertionError("Corrupt debit was accepted");
			} catch (java.io.IOException expected) {
				assert expected.getMessage().contains("checksum");
			}
			System.out.println("PickupLedger tests passed");
		} finally {
			java.util.List<java.nio.file.Path> entries;
			try (var files = Files.walk(root)) {
				entries = files.sorted(Comparator.reverseOrder()).toList();
			}
			for (var file : entries) {
				Files.deleteIfExists(file);
			}
		}
	}
}
