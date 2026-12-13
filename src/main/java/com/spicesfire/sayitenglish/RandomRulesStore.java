package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/** Persistence for a server's random-challenge rules; the integration supplies the world-local path.
 *
 * <p>Missing files return defaults. Malformed or unknown versions fail closed with an IOException
 * and are never overwritten by load. Save writes a sibling temporary file before replacing the
 * previous file. Caller is responsible for checking admin permissions and reporting errors.
 */
public final class RandomRulesStore {
	private static final String VERSION = "1";
	private final Path file;

	public RandomRulesStore(Path file) {
		this.file = file.toAbsolutePath();
	}

	public RandomChallengeRules load() throws IOException {
		if (Files.notExists(file)) {
			return RandomChallengeRules.defaults();
		}
		Properties data = new Properties();
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			data.load(reader);
		} catch (IllegalArgumentException e) {
			throw new IOException("Malformed random challenge rules: " + file, e);
		}
		try {
			if (!VERSION.equals(required(data, "version"))) {
				throw new IllegalArgumentException("Unsupported rules version");
			}
			int seconds = Integer.parseInt(required(data, "seconds"));
			int score = Integer.parseInt(required(data, "passScore"));
			String allow = required(data, "allowServerRecognition");
			if (!allow.equals("true") && !allow.equals("false")) {
				throw new IllegalArgumentException("Invalid allowServerRecognition");
			}
			String disabled = required(data, "disabledLanguages");
			String pickup = data.getProperty("pickupChallenges", "false").trim();
			if (!pickup.equals("true") && !pickup.equals("false")) {
				throw new IllegalArgumentException("Invalid pickupChallenges");
			}
			String unlocks = data.getProperty("permanentUnlocks", "false").trim();
			if (!unlocks.equals("true") && !unlocks.equals("false")) {
				throw new IllegalArgumentException("Invalid permanentUnlocks");
			}
			Set<String> codes = new HashSet<>();
			if (!disabled.isEmpty()) {
				codes.addAll(Arrays.asList(disabled.split(",", -1)));
			}
			return new RandomChallengeRules(seconds, score, Boolean.parseBoolean(allow), codes,
					Boolean.parseBoolean(pickup), Boolean.parseBoolean(unlocks));
		} catch (IllegalArgumentException e) {
			throw new IOException("Invalid random challenge rules: " + file + ": " + e.getMessage(), e);
		}
	}

	private static String required(Properties data, String key) {
		String value = data.getProperty(key);
		if (value == null) {
			throw new IllegalArgumentException("Missing " + key);
		}
		return value.trim();
	}

	public void save(RandomChallengeRules rules) throws IOException {
		java.util.Objects.requireNonNull(rules, "rules");
		Path parent = file.getParent();
		Files.createDirectories(parent);
		Path temporary = Files.createTempFile(parent, "sayit-rules-", ".tmp");
		try {
			Properties data = new Properties();
			data.setProperty("version", VERSION);
			data.setProperty("seconds", Integer.toString(rules.seconds()));
			data.setProperty("passScore", Integer.toString(rules.passScore()));
			data.setProperty("allowServerRecognition", Boolean.toString(rules.allowServerRecognition()));
			data.setProperty("pickupChallenges", Boolean.toString(rules.pickupChallenges()));
			data.setProperty("permanentUnlocks", Boolean.toString(rules.permanentUnlocks()));
			data.setProperty("disabledLanguages", String.join(",", new TreeSet<>(rules.disabledLanguages())));
			try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
				data.store(writer, "SayIt random challenge server rules");
			}
			try {
				Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temporary);
		}
	}
}
