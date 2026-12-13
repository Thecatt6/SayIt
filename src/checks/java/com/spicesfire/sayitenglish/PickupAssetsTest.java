package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class PickupAssetsTest {
	public static void main(String[] args) throws Exception {
		var root = Files.createTempDirectory("sayit-pickup-assets-test");
		try {
			var source = root.resolve("model.zip");
			try (var zip = new ZipOutputStream(Files.newOutputStream(source))) {
				zip.putNextEntry(new ZipEntry("model/am/final.mdl"));
				zip.write(42);
			}
			var target = root.resolve("models").resolve("model.zip");
			var asset = new PickupAssets.Asset(target, source.toUri().toString(), Files.size(source), () -> Files.exists(target));
			assert PickupAssets.status(asset).stage() == PickupAssetStatus.Stage.QUEUED;
			assert PickupAssets.status(null).stage() == PickupAssetStatus.Stage.UNAVAILABLE;
			PickupAssets.install(asset);
			assert PickupAssets.status(asset).stage() == PickupAssetStatus.Stage.READY;
			assert Files.mismatch(source, target) == -1;
			PickupAssets.install(asset);
			assert Files.mismatch(source, target) == -1;

			var corrupt = root.resolve("models").resolve("corrupt.bin");
			try {
				PickupAssets.install(new PickupAssets.Asset(corrupt, source.toUri().toString(), 0, () -> false));
				throw new AssertionError("An invalid model was published");
			} catch (IOException expected) {
				assert Files.notExists(corrupt);
			}

			var first = new PickupUnlocks(root.resolve("first.txt"));
			first.learn("minecraft:diamond");
			assert new PickupUnlocks(root.resolve("first.txt")).knows("minecraft:diamond");
			assert !new PickupUnlocks(root.resolve("second.txt")).knows("minecraft:diamond");
			System.out.println("PickupAssets tests passed");
		} finally {
			try (var entries = Files.walk(root)) {
				for (var file : entries.sorted(Comparator.reverseOrder()).toList()) {
					Files.deleteIfExists(file);
				}
			}
		}
	}
}
