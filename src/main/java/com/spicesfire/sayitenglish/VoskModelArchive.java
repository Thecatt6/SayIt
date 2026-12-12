package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipInputStream;

/** Installs a Vosk archive without exposing a partly extracted model to the speech engine. */
public final class VoskModelArchive {
	private VoskModelArchive() { }

	public static boolean hasRequiredFiles(Path model) {
		return nonemptyFile(model.resolve("am/final.mdl")) && nonemptyFile(model.resolve("conf/model.conf"))
				|| nonemptyFile(model.resolve("final.mdl")) && nonemptyFile(model.resolve("mfcc.conf"));
	}

	private static boolean nonemptyFile(Path path) {
		try {
			return Files.isRegularFile(path) && Files.size(path) > 0;
		} catch (IOException e) {
			return false;
		}
	}

	public static synchronized void install(Path archive, Path models, String name) throws IOException {
		Path target = models.resolve(name);
		if (hasRequiredFiles(target)) {
			return;
		}

		Path staging = Files.createTempDirectory(models, "sayit-vosk-");
		Path payload = Files.createDirectory(staging.resolve("files"));
		Path previous = staging.resolve("previous");
		boolean keepBackup = false;
		try {
			extract(archive, payload);
			Path model = locate(payload, name);
			Files.writeString(model.resolve(".sayitenglish-ok"), "ok");

			if (Files.exists(target)) {
				Files.move(target, previous);
			}
			try {
				Files.move(model, target);
			} catch (IOException failure) {
				if (Files.exists(previous)) {
					try {
						Files.move(previous, target);
					} catch (IOException restoreFailure) {
						keepBackup = true;
						failure.addSuppressed(restoreFailure);
					}
				}
				throw failure;
			}
		} finally {
			if (!keepBackup) {
				deleteTree(staging);
			}
		}
	}

	private static void extract(Path archive, Path root) throws IOException {
		try (var zip = new ZipInputStream(Files.newInputStream(archive))) {
			for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
				Path path = root.resolve(entry.getName().replace('\\', '/')).normalize();
				if (!path.startsWith(root)) {
					throw new IOException("Entry outside the Vosk archive directory: " + entry.getName());
				}
				if (entry.isDirectory()) {
					Files.createDirectories(path);
				} else {
					Files.createDirectories(path.getParent());
					Files.copy(zip, path, StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}
	}

	private static Path locate(Path payload, String name) throws IOException {
		if (hasRequiredFiles(payload)) {
			return payload;
		}
		Path named = payload.resolve(name);
		if (hasRequiredFiles(named)) {
			return named;
		}
		try (var children = Files.list(payload)) {
			List<Path> models = children.filter(VoskModelArchive::hasRequiredFiles).limit(2).toList();
			if (models.size() == 1) {
				return models.get(0);
			}
		}
		throw new IOException("Vosk archive has no unique complete model");
	}

	private static void deleteTree(Path path) throws IOException {
		List<Path> entries;
		try (var walk = Files.walk(path)) {
			entries = walk.sorted(Comparator.reverseOrder()).toList();
		}
		for (Path entry : entries) {
			Files.deleteIfExists(entry);
		}
	}
}
