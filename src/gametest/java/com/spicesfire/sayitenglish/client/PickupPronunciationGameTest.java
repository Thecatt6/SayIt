package com.spicesfire.sayitenglish.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import javax.sound.sampled.AudioSystem;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

public final class PickupPronunciationGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		String fixture = System.getenv("SAYIT_TTS_FIXTURE");
		if (fixture == null) {
			return;
		}
		try {
			Path source = Path.of(fixture);
			Files.createDirectories(Piper.folder());
			Path distributed = Piper.folder().resolve(source.getFileName());
			Files.copy(source, distributed, StandardCopyOption.REPLACE_EXISTING);
			Piper.prepare("en");
			context.waitFor(mc -> Piper.ready("en"), 400);
			Path spoken = Piper.render("Diamond", "en", false, Piper.pitch("en"));
			if (spoken == null || !Files.isRegularFile(distributed)) {
				throw new AssertionError("Pronunciation did not render or removed the supplied archive");
			}
			try (var audio = AudioSystem.getAudioInputStream(spoken.toFile())) {
				if (audio.getFrameLength() < 1_000) {
					throw new AssertionError("Pronunciation did not produce a usable WAV");
				}
			}
		} catch (Exception e) {
			throw new AssertionError("Failed to render offline pronunciation", e);
		}
	}
}
