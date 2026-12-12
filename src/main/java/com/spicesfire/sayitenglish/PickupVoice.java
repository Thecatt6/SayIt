package com.spicesfire.sayitenglish;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import com.google.gson.JsonParser;
import com.spicesfire.sayitenglish.platform.Platform;
import com.spicesfire.sayitenglish.speech.PickupSpeech;

public final class PickupVoice {
	public interface Decoder extends AutoCloseable {
		short[] decode(byte[] audio);
		@Override void close();
	}

	public interface Transport {
		boolean connected(UUID player);
		Decoder decoder();
	}

	record Target(String text, PickupSpeech.Model model) { }

	private static final byte[] END = new byte[0];
	private static final Semaphore SLOTS = new Semaphore(2);
	private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();
	private static final Map<Path, Map<String, String>> TRANSLATIONS = new HashMap<>();
	private static volatile Transport transport;

	private PickupVoice() { }

	public static void connect(Transport bridge) {
		transport = bridge;
	}

	public static void disconnect() {
		transport = null;
		for (Session session : SESSIONS.values()) {
			session.failed = true;
			session.close();
		}
	}

	public static void disconnect(UUID player) {
		Session session = SESSIONS.get(player);
		if (session != null) {
			session.failed = true;
			session.close();
		}
	}

	public static void frame(UUID player, byte[] opus) {
		Session session = SESSIONS.get(player);
		if (session != null && !session.closed && opus.length > 0 && opus.length <= 4096
				&& !session.frames.offer(opus.clone())) {
			session.failed = true;
			session.close();
		}
	}

	static Target target(UUID player, String namespace, String key, String code) {
		Transport bridge = transport;
		if (bridge == null || !bridge.connected(player)) {
			return null;
		}
		Languages.Lang language = Languages.of(code);
		Path root = Platform.I.configDir().resolve(SayIt.MOD_ID);
		PickupSpeech.Model model = PickupSpeech.find(root.resolve("models"), language);
		if (model == null) {
			return null;
		}
		String text = "";
		for (String locale : language.mcFiles()) {
			Path file = root.resolve("server-lang").resolve(namespace).resolve(locale + ".json");
			text = TRANSLATIONS.computeIfAbsent(file, PickupVoice::translations).getOrDefault(key, text);
		}
		return text.isBlank() || text.length() > 256 ? null : new Target(text, model);
	}

	private static Map<String, String> translations(Path file) {
		if (!Files.isRegularFile(file)) {
			return Map.of();
		}
		try (var reader = Files.newBufferedReader(file)) {
			var json = JsonParser.parseReader(reader).getAsJsonObject();
			var result = new HashMap<String, String>();
			for (var entry : json.entrySet()) {
				var value = entry.getValue();
				if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
					result.put(entry.getKey(), value.getAsString());
				}
			}
			return Map.copyOf(result);
		} catch (IOException | RuntimeException e) {
			SayIt.LOGGER.warn("Could not read pickup translations from {}", file, e);
			return Map.of();
		}
	}

	static Session start(UUID player, Target target, int minimumScore) {
		Transport bridge = transport;
		if (bridge == null || !bridge.connected(player) || !SLOTS.tryAcquire()) {
			return null;
		}
		Session session = new Session(player, bridge, target, minimumScore);
		if (SESSIONS.putIfAbsent(player, session) != null) {
			SLOTS.release();
			return null;
		}
		Thread.ofVirtual().name("sayit-pickup-voice").start(session::listen);
		return session;
	}

	static void clear() {
		for (Session session : SESSIONS.values()) {
			session.close();
		}
		TRANSLATIONS.clear();
	}

	static final class Session implements AutoCloseable {
		private final UUID player;
		private final Transport bridge;
		private final Target target;
		private final int minimumScore;
		private final ArrayBlockingQueue<byte[]> frames = new ArrayBlockingQueue<>(96);
		private volatile boolean closed;
		private volatile boolean ready;
		private volatile boolean failed;
		private volatile int score;

		private Session(UUID player, Transport bridge, Target target, int minimumScore) {
			this.player = player;
			this.bridge = bridge;
			this.target = target;
			this.minimumScore = minimumScore;
		}

		boolean ready() { return ready; }
		boolean failed() { return failed || !bridge.connected(player); }
		int score() { return score; }

		private void listen() {
			try (PickupSpeech speech = target.model().open(); Decoder decoder = bridge.decoder()) {
				// Drop anything sent before native setup finished. No audio is written to disk.
				frames.clear();
				boolean phonetic = target.text().chars().allMatch(ch -> ch < 0x250);
				while (!closed && score < minimumScore) {
					byte[] packet = frames.poll(200, TimeUnit.MILLISECONDS);
					if (packet == END || closed) {
						break;
					}
					short[] pcm = packet == null ? new short[3_200] : downsample(decoder.decode(packet));
					boolean voiced = voiced(pcm);
					if (!ready && !voiced) {
						continue;
					}
					ready = true;
					String guess = speech.accept(pcm, voiced);
					if (!guess.isEmpty()) {
						score = Math.max(score, Scorer.score(guess, target.text(), phonetic));
					}
				}
			} catch (IOException | RuntimeException | LinkageError e) {
				if (!closed) {
					failed = true;
					SayIt.LOGGER.warn("Server pickup recognition failed", e);
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				failed = true;
			} finally {
				frames.clear();
				closed = true;
				SESSIONS.remove(player, this);
				SLOTS.release();
			}
		}

		@Override
		public void close() {
			closed = true;
			frames.clear();
			frames.offer(END);
		}
	}

	static short[] downsample(short[] pcm) {
		short[] result = new short[pcm.length / 3];
		for (int i = 0; i < result.length; i++) {
			int offset = i * 3;
			result[i] = (short) ((pcm[offset] + pcm[offset + 1] + pcm[offset + 2]) / 3);
		}
		return result;
	}

	private static boolean voiced(short[] pcm) {
		for (short sample : pcm) {
			if (Math.abs((int) sample) > 160) {
				return true;
			}
		}
		return false;
	}
}
*///?}
