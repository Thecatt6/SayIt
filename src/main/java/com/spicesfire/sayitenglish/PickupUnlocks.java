package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/** Permanent pickup mastery for one player in one world. */
final class PickupUnlocks {
	private final Path file;
	private final Set<String> unlocked;

	PickupUnlocks(Path file) throws IOException {
		this.file = file;
		unlocked = Files.notExists(file) ? new HashSet<>() : new HashSet<>(Files.readAllLines(file));
	}

	boolean knows(String itemId) {
		return unlocked.contains(itemId);
	}

	void learn(String itemId) throws IOException {
		if (knows(itemId)) {
			return;
		}
		Set<String> saved = new TreeSet<>(unlocked);
		saved.add(itemId);
		PickupLedger.replace(file, temporary -> Files.write(temporary, saved));
		unlocked.add(itemId);
	}
}
