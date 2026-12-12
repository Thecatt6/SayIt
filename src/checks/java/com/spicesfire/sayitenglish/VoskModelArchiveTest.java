package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class VoskModelArchiveTest {
	public static void main(String[] args) throws IOException {
		Path models = Files.createTempDirectory("sayit-vosk-test-");
		try {
			Path archive = models.resolve("original.zip");
			Path target = models.resolve("model");
			Files.createDirectories(target.resolve("am"));
			Files.writeString(target.resolve(".sayitenglish-ok"), "old marker");

			zip(archive, "wrapped/am/final.mdl");
			expectRejected(archive, models, "model");
			assert Files.exists(target.resolve(".sayitenglish-ok"));
			assert !VoskModelArchive.hasRequiredFiles(target);

			zip(archive, "wrapped/am/final.mdl", "wrapped/conf/model.conf");
			VoskModelArchive.install(archive, models, "model");
			assert VoskModelArchive.hasRequiredFiles(target);
			assert Files.isRegularFile(archive);

			zip(archive, "final.mdl", "mfcc.conf");
			VoskModelArchive.install(archive, models, "older-model");
			assert VoskModelArchive.hasRequiredFiles(models.resolve("older-model"));

			zip(archive, "../../../outside.bin", "final.mdl", "mfcc.conf");
			expectRejected(archive, models, "bad-model");
			assert Files.notExists(models.resolve("bad-model"));
			try (var children = Files.list(models)) {
				assert children.noneMatch(path -> path.getFileName().toString().startsWith("sayit-vosk-"));
			}
			System.out.println("VoskModelArchive tests passed");
		} finally {
			List<Path> entries;
			try (var all = Files.walk(models)) {
				entries = all.sorted(Comparator.reverseOrder()).toList();
			}
			for (Path entry : entries) {
				Files.deleteIfExists(entry);
			}
		}
	}

	private static void zip(Path archive, String... names) throws IOException {
		try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
			for (String name : names) {
				zip.putNextEntry(new ZipEntry(name));
				zip.write(42);
				zip.closeEntry();
			}
		}
	}

	private static void expectRejected(Path archive, Path models, String name) throws IOException {
		try {
			VoskModelArchive.install(archive, models, name);
			throw new AssertionError("Invalid archive was installed");
		} catch (IOException expected) {
			assert Files.isRegularFile(archive);
		}
	}

}
