package com.spicesfire.sayitenglish;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.random.RandomGenerator;

/** Server-side language selection for the planned random-item challenge.
 *
 * <p>The exclusions are language codes from {@link Languages#ALL}. An empty set enables every
 * registered offline language. Selection does not inspect client model availability: if the chosen
 * language cannot be used, the caller must return the item without applying a penalty.
 */
public final class RandomLanguagePolicy {
	private final Set<String> disabled;
	private final List<Languages.Lang> enabled;

	public RandomLanguagePolicy(Set<String> disabled) {
		Objects.requireNonNull(disabled, "disabled");
		this.disabled = Set.copyOf(disabled);
		for (String code : this.disabled) {
			if (!Languages.known(code)) {
				throw new IllegalArgumentException("Unknown language: " + code);
			}
		}
		enabled = Languages.ALL.stream()
				.filter(Languages.Lang::offline)
				.filter(language -> !this.disabled.contains(language.code()))
				.toList();
	}

	/** Immutable list in the same order as the registered languages, useful for an admin menu. */
	public List<Languages.Lang> enabled() {
		return enabled;
	}

	/** No language is selected when every supported language has been disabled. */
	public Optional<Languages.Lang> choose(RandomGenerator random) {
		Objects.requireNonNull(random, "random");
		return enabled.isEmpty() ? Optional.empty() : Optional.of(enabled.get(random.nextInt(enabled.size())));
	}
}
