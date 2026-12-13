package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipFile;

/** One background worker per process, shared by the client and the integrated server. */
public final class PickupAssets {
	private static final String VOSK_SOURCE = "https://alphacephei.com/vosk/models/";
	private static final Map<Object, List<Asset>> PLANS = new LinkedHashMap<>();
	private static boolean working;

	public record Asset(Path path, String source, long expectedSize, BooleanSupplier ready) {
		public Asset {
			path = path.toAbsolutePath().normalize();
		}
	}

	private PickupAssets() { }

	public static Asset recognition(Path folder, Languages.Lang language, BooleanSupplier cached) {
		String url = language.voskModel().isEmpty() ? language.whisperModel() : VOSK_SOURCE + language.voskModel() + ".zip";
		String name = url.substring(url.lastIndexOf('/') + 1);
		Path target = folder.resolve(name);
		return new Asset(target, url, 0, () -> Files.isRegularFile(target) || cached.getAsBoolean());
	}

	public static synchronized void update(Object owner, List<Asset> files) {
		if (files.isEmpty()) {
			PLANS.remove(owner);
			return;
		}
		PLANS.put(owner, List.copyOf(files));
		if (!working) {
			working = true;
			Thread thread = new Thread(PickupAssets::run, "sayit-pickup-assets");
			thread.setDaemon(true);
			thread.start();
		}
	}

	private static void run() {
		Set<Path> attempted = new HashSet<>();
		for (;;) {
			Asset next = null;
			synchronized (PickupAssets.class) {
				List<Asset> files = new ArrayList<>();
				PLANS.values().forEach(files::addAll);
				for (Asset candidate : files) {
					if (attempted.add(candidate.path())) {
						next = candidate;
						break;
					}
				}
				if (next == null) {
					working = false;
					return;
				}
			}
			try {
				if (!next.ready().getAsBoolean()) {
					SayIt.LOGGER.info("Downloading pickup speech asset: {}", next.path().getFileName());
					install(next);
					SayIt.LOGGER.info("Pickup speech asset ready: {}", next.path().getFileName());
				}
			} catch (IOException | RuntimeException e) {
				SayIt.LOGGER.warn("Could not prepare pickup speech asset {}: {}", next.path().getFileName(), e.toString());
			}
		}
	}

	static void install(Asset asset) throws IOException {
		Path target = asset.path();
		Files.createDirectories(target.getParent());
		Path part = Files.createTempFile(target.getParent(), "sayit-pickup-", ".part");
		try {
			var connection = URI.create(asset.source()).toURL().openConnection();
			connection.setConnectTimeout(20_000);
			connection.setReadTimeout(30_000);
			long length = connection.getContentLengthLong();
			try (var input = connection.getInputStream()) {
				Files.copy(input, part, StandardCopyOption.REPLACE_EXISTING);
			}
			long actual = Files.size(part);
			if (actual == 0 || (length >= 0 && length != actual)
					|| (asset.expectedSize() > 0 && asset.expectedSize() != actual)) {
				throw new IOException("Incomplete speech asset");
			}
			String file = target.getFileName().toString();
			if (file.endsWith(".zip")) {
				try (var zip = new ZipFile(part.toFile())) {
					if (zip.size() == 0) {
						throw new IOException("Empty model archive");
					}
				}
			} else {
				try (var input = Files.newInputStream(part)) {
					var header = input.readNBytes(4);
					String magic = new String(header, java.nio.charset.StandardCharsets.US_ASCII);
					if (file.endsWith(".bin") && (actual < 1_000_000 || (!magic.equals("lmgg") && !magic.equals("ggml")))) {
						throw new IOException("Invalid Whisper model");
					}
					if (file.endsWith(".tar.bz2") && !magic.startsWith("BZh")) {
						throw new IOException("Invalid voice archive");
					}
				}
			}
			if (!asset.ready().getAsBoolean()) {
				Files.move(part, target, StandardCopyOption.ATOMIC_MOVE);
			}
		} finally {
			Files.deleteIfExists(part);
		}
	}
}
