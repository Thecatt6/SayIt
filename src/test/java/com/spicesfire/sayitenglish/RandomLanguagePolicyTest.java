package com.spicesfire.sayitenglish;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

/** Standalone smoke tests: run with assertions enabled after compiling with Languages. */
public final class RandomLanguagePolicyTest {
	public static void main(String[] args) {
		var all = new RandomLanguagePolicy(Set.of());
		assert all.enabled().size() == Languages.ALL.stream().filter(Languages.Lang::offline).count();
		assert all.enabled().stream().anyMatch(l -> l.code().equals("ja"));

		Set<String> excluded = new HashSet<>(Set.of("en", "ja"));
		var policy = new RandomLanguagePolicy(excluded);
		excluded.clear(); // policy must not change when the caller mutates their set
		Random random = new Random(42);
		for (int i = 0; i < 1000; i++) {
			String code = policy.choose(random).orElseThrow().code();
			assert !code.equals("en") && !code.equals("ja");
		}
		var allDisabled = Languages.ALL.stream().map(Languages.Lang::code).collect(Collectors.toSet());
		assert new RandomLanguagePolicy(allDisabled).choose(random).isEmpty();
		try {
			new RandomLanguagePolicy(Set.of("unknown-code"));
			throw new AssertionError("unknown language accepted");
		} catch (IllegalArgumentException expected) {
			// Invalid configuration must not silently enable an unintended language.
		}
		System.out.println("RandomLanguagePolicy tests passed");
	}
}
