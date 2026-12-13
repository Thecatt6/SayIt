package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Set;

/** Standalone rules persistence tests. Run with assertions enabled. */
public final class RandomRulesStoreTest {
	public static void main(String[] args) throws Exception {
		var dir = Files.createTempDirectory("sayit-rules-test-");
		var file = dir.resolve("world").resolve("sayit.properties");
		var store = new RandomRulesStore(file);
		try {
			assert store.load().equals(RandomChallengeRules.defaults());
			assert Files.notExists(file);
			var rules = new RandomChallengeRules(23, 81, false, Set.of("ja", "ar"), true, true);
			store.save(rules);
			assert store.load().equals(rules);
			assert rules.withLanguage("ja", true).pickupChallenges();
			assert rules.withLanguage("ja", true).permanentUnlocks();
			store.save(RandomChallengeRules.defaults());
			assert store.load().equals(RandomChallengeRules.defaults());
			String invalid = "version=1\nseconds=12\npassScore=75\nallowServerRecognition=maybe\ndisabledLanguages=\n";
			Files.writeString(file, invalid.replace("maybe", "false"));
			assert store.load().equals(RandomChallengeRules.defaults());
			Files.writeString(file, invalid);
			try {
				store.load();
				throw new AssertionError("Invalid file was accepted");
			} catch (IOException expected) {
				assert Files.readString(file).equals(invalid); // bad config is never rewritten
			}
			Files.writeString(file, invalid.replace("maybe", "false").replace("version=1", "version=2"));
			try {
				store.load();
				throw new AssertionError("Unknown version was accepted");
			} catch (IOException expected) {
				// expected
			}
			System.out.println("RandomRulesStore tests passed");
		} finally {
			try (var files = Files.walk(dir)) {
				for (var path : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
					Files.deleteIfExists(path);
				}
			}
		}
	}
}
