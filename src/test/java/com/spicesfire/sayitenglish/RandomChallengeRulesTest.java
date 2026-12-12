package com.spicesfire.sayitenglish;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Standalone validation and immutable-snapshot tests. Run with assertions enabled. */
public final class RandomChallengeRulesTest {
	public static void main(String[] args) {
		var defaults = RandomChallengeRules.defaults();
		assert defaults.disabledLanguages().isEmpty();
		assert !defaults.allowServerRecognition();
		var updated = defaults.withLanguage("ja", false);
		assert defaults.disabledLanguages().isEmpty();
		assert updated.disabledLanguages().contains("ja");
		assert updated.withLanguage("ja", true).disabledLanguages().isEmpty();
		var random = new Random(1);
		for (int i = 0; i < 1000; i++) {
			assert !updated.chooseLanguage(random).orElseThrow().code().equals("ja");
		}
		var mutable = new HashSet<>(Set.of("it"));
		var snapshot = new RandomChallengeRules(12, 75, false, mutable);
		mutable.clear();
		assert snapshot.disabledLanguages().contains("it");
		expectInvalid(() -> new RandomChallengeRules(0, 75, false, Set.of()));
		expectInvalid(() -> new RandomChallengeRules(121, 75, false, Set.of()));
		expectInvalid(() -> new RandomChallengeRules(12, 0, false, Set.of()));
		expectInvalid(() -> new RandomChallengeRules(12, 101, false, Set.of()));
		expectInvalid(() -> defaults.withLanguage("not-a-language", false));
		System.out.println("RandomChallengeRules tests passed");
	}

	private static void expectInvalid(Runnable r) {
		try {
			r.run();
			throw new AssertionError("Expected invalid rules to be rejected");
		} catch (IllegalArgumentException expected) {
			// expected
		}
	}
}
