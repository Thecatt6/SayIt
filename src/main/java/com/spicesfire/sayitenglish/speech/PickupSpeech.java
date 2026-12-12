package com.spicesfire.sayitenglish.speech;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import com.google.gson.JsonParser;
import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.VoskModelArchive;

import io.github.givimad.whisperjni.WhisperContext;
import io.github.givimad.whisperjni.WhisperFullParams;
import io.github.givimad.whisperjni.WhisperJNI;
import io.github.givimad.whisperjni.WhisperSamplingStrategy;

public interface PickupSpeech extends AutoCloseable {
	String accept(short[] samples, boolean voiced);

	@Override
	void close();

	record Model(Path path, Path archive, String name, String language, boolean vosk) {
		public PickupSpeech open() throws IOException {
			if (vosk) {
				if (archive != null) {
					VoskModelArchive.install(archive, path.getParent(), name);
				}
				var model = VoskRaw.loadModel(path.toString());
				VoskRaw recognizer;
				try {
					recognizer = new VoskRaw(model, null);
				} catch (RuntimeException | LinkageError e) {
					VoskRaw.freeModel(model);
					throw e;
				}
				return new PickupSpeech() {
					@Override
					public String accept(short[] samples, boolean voiced) {
						byte[] pcm = new byte[samples.length * 2];
						for (int i = 0; i < samples.length; i++) {
							pcm[2 * i] = (byte) samples[i];
							pcm[2 * i + 1] = (byte) (samples[i] >>> 8);
						}
						boolean complete = recognizer.accept(pcm, pcm.length);
						var json = JsonParser.parseString(complete ? recognizer.result() : recognizer.partialResult()).getAsJsonObject();
						var value = json.get(complete ? "text" : "partial");
						return value == null ? "" : value.getAsString();
					}

					@Override
					public void close() {
						recognizer.close();
						VoskRaw.freeModel(model);
					}
				};
			}
			return new Whisper(path, language);
		}
	}

	static Model find(Path models, Languages.Lang language) {
		String vosk = language.voskModel();
		if (!vosk.isEmpty()) {
			Path path = models.resolve(vosk);
			Path archive = models.resolve(vosk + ".zip");
			if (VoskModelArchive.hasRequiredFiles(path)) {
				return new Model(path, null, vosk, language.code(), true);
			}
			return Files.isRegularFile(archive) ? new Model(path, archive, vosk, language.code(), true) : null;
		}
		String url = language.whisperModel();
		if (url.isEmpty()) {
			return null;
		}
		String name = url.substring(url.lastIndexOf('/') + 1);
		Path path = models.resolve(name);
		String code = switch (language.code()) {
			case "fil" -> "tl";
			case "yue" -> "zh";
			default -> language.code();
		};
		return Files.isRegularFile(path) ? new Model(path, null, name, code, false) : null;
	}

	final class Whisper implements PickupSpeech {
		private final WhisperJNI binding;
		private final WhisperContext context;
		private final WhisperFullParams params = new WhisperFullParams(WhisperSamplingStrategy.GREEDY);
		private final float[] audio = new float[32_000];
		private int length;
		private int silence;

		private Whisper(Path model, String language) throws IOException {
			WhisperJNI.loadLibrary();
			binding = new WhisperJNI();
			context = binding.init(model);
			params.language = language;
			params.translate = false;
			params.noContext = true;
			params.noTimestamps = true;
			params.singleSegment = true;
			params.suppressBlank = true;
			params.suppressNonSpeechTokens = true;
			params.printProgress = false;
			params.printRealtime = false;
			params.printTimestamps = false;
			params.printSpecial = false;
			params.nThreads = 2;
		}

		@Override
		public String accept(short[] samples, boolean voiced) {
			if (length == 0 && !voiced) {
				return "";
			}
			int count = Math.min(samples.length, audio.length - length);
			for (int i = 0; i < count; i++) {
				audio[length++] = samples[i] / 32768f;
			}
			silence = voiced ? 0 : silence + count;
			if (length < audio.length && silence < 3_200) {
				return "";
			}
			float[] utterance = Arrays.copyOf(audio, length + 1_600);
			length = 0;
			silence = 0;
			params.audioCtx = Math.min(1500, utterance.length * 50 / 16_000 + 128);
			if (binding.full(context, params, utterance, utterance.length) != 0) {
				throw new IllegalStateException("Whisper could not decode the voice frame");
			}
			StringBuilder text = new StringBuilder();
			for (int i = 0; i < binding.fullNSegments(context); i++) {
				text.append(binding.fullGetSegmentText(context, i));
			}
			return text.toString().trim();
		}

		@Override
		public void close() {
			binding.free(context);
			Arrays.fill(audio, 0);
		}
	}
}
*///?}
