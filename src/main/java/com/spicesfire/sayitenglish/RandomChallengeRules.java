package com.spicesfire.sayitenglish;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.random.RandomGenerator;
import java.util.Optional;

/** Immutable, validated server rules for the forthcoming random-item mode.
 *
 * <p>Mutations return a new snapshot. The game integration must persist the snapshot on the
 * server and check operator permissions for every modification; this type is not an access control.
 * Enabling server recognition here does not itself install or activate a voice-chat integration.
 */
public record RandomChallengeRules(int seconds, int passScore, boolean allowServerRecognition,
		Set<String> disabledLanguages, boolean pickupChallenges, boolean permanentUnlocks) {
	public static final int MIN_SECONDS = 5;
	public static final int MAX_SECONDS = 120;
	public static final int MIN_SCORE = 1;
	public static final int MAX_SCORE = 100;

	public RandomChallengeRules {
		if (seconds < MIN_SECONDS || seconds > MAX_SECONDS) {
			throw new IllegalArgumentException("seconds must be between " + MIN_SECONDS + " and " + MAX_SECONDS);
		}
		if (passScore < MIN_SCORE || passScore > MAX_SCORE) {
			throw new IllegalArgumentException("passScore must be between " + MIN_SCORE + " and " + MAX_SCORE);
		}
		disabledLanguages = Set.copyOf(Objects.requireNonNull(disabledLanguages, "disabledLanguages"));
		new RandomLanguagePolicy(disabledLanguages); // reject misspelled or unsupported language codes
	}

	public static RandomChallengeRules defaults() {
		return new RandomChallengeRules(12, 75, false, Set.of());
	}

	public RandomChallengeRules(int seconds, int passScore, boolean allowServerRecognition,
			Set<String> disabledLanguages) {
		this(seconds, passScore, allowServerRecognition, disabledLanguages, false, false);
	}

	public RandomChallengeRules(int seconds, int passScore, boolean allowServerRecognition,
			Set<String> disabledLanguages, boolean pickupChallenges) {
		this(seconds, passScore, allowServerRecognition, disabledLanguages, pickupChallenges, false);
	}

	/** Enable or disable a known language; all-disabled is permitted and means no challenge. */
	public RandomChallengeRules withLanguage(String code, boolean enabled) {
		if (!Languages.known(code)) {
			throw new IllegalArgumentException("Unknown language: " + code);
		}
		Set<String> disabled = new HashSet<>(disabledLanguages);
		if (enabled) {
			disabled.remove(code);
		} else {
			disabled.add(code);
		}
		return new RandomChallengeRules(seconds, passScore, allowServerRecognition, disabled, pickupChallenges, permanentUnlocks);
	}

	public java.util.List<Languages.Lang> enabledLanguages() {
		return new RandomLanguagePolicy(disabledLanguages).enabled();
	}

	public Optional<Languages.Lang> chooseLanguage(RandomGenerator random) {
		return new RandomLanguagePolicy(disabledLanguages).choose(random);
	}
}
