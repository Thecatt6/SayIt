package com.spicesfire.sayitenglish.client;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import com.spicesfire.sayitenglish.ChallengeManager;
import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.Scorer;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

final class RandomPickupHud {
	private static RandomPickupHud current;
	private static KeyMapping serverVoiceKey;
	private static KeyMapping cancelKey;
	private final Packets.PickupOffer offer;
	private final ItemStack stack;
	private final String subject;
	private final String localReading;
	private final String serverReading;
	private final Languages.Lang language;
	private final String localWord;
	private final String serverWord;
	private final List<String> alternatives;
	private final SpeechEngine engine;
	private enum Route { CHOOSE, LOCAL, SERVER }
	private Route route;
	private boolean openingMic;
	private boolean readySent;
	private boolean started;
	private boolean answerSent;
	private volatile boolean closed;
	private volatile long lastAudio;
	private volatile boolean inputSeen;
	private int remainingTicks;
	private int result = -1;
	private int resultTicks;
	private static final int PANEL_MAX_WIDTH = 290;

	private RandomPickupHud(Packets.PickupOffer offer, ItemStack stack, Languages.Lang language,
			String localWord, String serverWord, List<String> alternatives) {
		this.offer = offer;
		this.stack = stack;
		this.subject = Component.translatable("sayitenglish.pickup.subject",
				offer.count(), stack.getHoverName(), language.selfName()).getString();
		this.localReading = reading(localWord, language.code());
		this.serverReading = reading(serverWord, language.code());
		this.language = language;
		this.localWord = localWord;
		this.serverWord = serverWord;
		this.alternatives = alternatives;
		this.engine = SpeechEngine.forConfig("offline", language.code());
		this.route = serverWord.isBlank() ? Route.LOCAL : Route.CHOOSE;
	}

	static void init(ClientPlatform client) {
		serverVoiceKey = ClientCompat.key("key.sayitenglish.pickup_server", InputConstants.KEY_J);
		cancelKey = ClientCompat.key("key.sayitenglish.pickup_cancel", InputConstants.KEY_X);
		client.registerKey(serverVoiceKey);
		client.registerKey(cancelKey);
		client.hudLayer(SayIt.id("pickup"), RandomPickupHud::render);
	}

	static boolean visible() {
		return current != null;
	}

	static void leave() {
		if (current != null) {
			current.closeAudio();
			current = null;
		}
	}

	static void tick(Minecraft mc) {
		while (serverVoiceKey.consumeClick()) {
			if (current != null && ClientCompat.currentScreen(mc) == null && current.result < 0
					&& !current.closed && current.route == Route.CHOOSE) {
				current.route = Route.SERVER;
				send(current.offer.id(), Packets.PickupAnswer.USE_SERVER_VOICE);
			}
		}
		while (cancelKey.consumeClick()) {
			if (current != null && ClientCompat.currentScreen(mc) == null && current.canCancel()) {
				current.unavailable();
			}
		}
		if (current != null) {
			current.advance(ClientCompat.currentScreen(mc) == null);
		}
	}

	static void chooseLocal() {
		if (current != null && current.result < 0 && !current.closed
				&& current.route == Route.CHOOSE && !current.localWord.isBlank()) {
			current.route = Route.LOCAL;
		}
	}

	static void pronounce(boolean slow) {
		if (current != null && current.result < 0 && !current.closed && current.route != Route.SERVER) {
			Speaker.say(current.word(), current.language.code(), slow);
		}
	}

	static void open(Packets.PickupOffer offer) {
		open(offer, "");
	}

	static void openVoice(Packets.PickupVoiceOffer offer) {
		open(offer.pickup(), offer.word());
	}

	private static void open(Packets.PickupOffer offer, String serverWord) {
		Minecraft mc = Minecraft.getInstance();
		Item item = ChallengeManager.item(offer.item());
		Languages.Lang language = Languages.of(offer.language());
		if (item == null || !Languages.known(offer.language()) || !language.offline() || mc.player == null) {
			send(offer.id(), Packets.PickupAnswer.UNAVAILABLE);
			return;
		}
		var names = ClientLanguage.loadFrom(mc.getResourceManager(), language.mcFiles(), false);
		String key = item.getDescriptionId();
		String target = names.has(key) && ModelStore.installed(language) ? Words.clean(names.getOrDefault(key)) : "";
		if (target.isBlank() && serverWord.isBlank()) {
			send(offer.id(), Packets.PickupAnswer.UNAVAILABLE);
			return;
		}
		List<String> alternatives = List.of("item.minecraft.diamond", "item.minecraft.stick", "block.minecraft.stone",
				"item.minecraft.apple", "item.minecraft.copper_ingot", "block.minecraft.oak_planks")
				.stream().filter(names::has).map(k -> Words.clean(names.getOrDefault(k)))
				.filter(word -> !word.isBlank() && !target.equals(word)).distinct().toList();
		leave();
		current = new RandomPickupHud(offer, new ItemStack(item), language, target, serverWord, alternatives);
	}

	static void receive(Packets.PickupStatus packet) {
		var screen = current;
		if (screen == null || screen.offer.id() != packet.id()) {
			return;
		}
		if (packet.status() == Packets.PickupStatus.STARTED) {
			screen.started = true;
			screen.remainingTicks = screen.offer.seconds() * 20;
			return;
		}
		screen.result = packet.status();
		screen.resultTicks = 32;
		screen.closeAudio();
	}

	private boolean canCancel() {
		return result < 0 && !closed && (route != Route.LOCAL || !readySent);
	}

	private String word() {
		return route == Route.LOCAL ? localWord : serverWord;
	}

	private void advance(boolean inGame) {
		if (result >= 0) {
			if (--resultTicks <= 0) {
				leave();
			}
			return;
		}
		if (closed) {
			return;
		}
		if (remainingTicks > 0) {
			remainingTicks--;
		}
		if (route != Route.LOCAL) {
			return;
		}
		if (!openingMic && inGame) {
			engine.prepare(language.code());
			Piper.prepare(language.code());
			if (engine.ready()) {
				openingMic = true;
				ChallengeSession.AUDIO.execute(this::openMicrophone);
			} else if (List.of("sayitenglish.hud.vosk_failed", "sayitenglish.hud.vosk_unsupported", "sayitenglish.hud.download_failed",
					"sayitenglish.hud.model_ask").contains(engine.statusKey())) {
				unavailable();
			}
		} else if (openingMic && !readySent && inputSeen && !Microphone.deadSilent) {
			readySent = true;
			send(offer.id(), Packets.PickupAnswer.READY);
		} else if (lastAudio != 0 && (Microphone.deadSilent || System.nanoTime() - lastAudio > 3_000_000_000L)) {
			unavailable();
		}
	}

	private void openMicrophone() {
		if (closed) {
			return;
		}
		try {
			engine.begin(new SpeechEngine.Request(language.code(), localWord, alternatives, this::guess));
			if (engine.listening() && Microphone.start((pcm, size) -> {
				lastAudio = System.nanoTime();
				inputSeen |= !Speaker.busy() && Microphone.rms(pcm, size) > 0;
				engine.feed(pcm, size);
			})) {
				return;
			}
		} catch (RuntimeException | LinkageError e) {
			SayIt.LOGGER.warn("Could not start pickup recognition", e);
		}
		Minecraft.getInstance().execute(this::unavailable);
	}

	private void guess(SpeechEngine.Guess guess) {
		if (closed || Speaker.busy()) {
			return;
		}
		String target = localWord;
		boolean phonetic = language.english() || target.chars().allMatch(ch -> ch < 0x250);
		int score = Scorer.score(guess.text(), target, phonetic);
		if (language.code().equals("ja")) {
			score = Math.max(score, Scorer.score(Japanese.katakana(guess.text()), Japanese.katakana(target), false));
		} else if (Languages.chinese(language.code())) {
			score = Math.max(score, Scorer.score(Romanizer.tones(guess.text()), Romanizer.tones(target), false));
		}
		if (guess.confidence() >= 0) {
			if (score < 95) {
				return;
			}
			score = (int) Math.round(Math.min(1.0, guess.confidence()) * 100);
		}
		int finalScore = score;
		if (finalScore >= offer.passScore()) {
			Minecraft.getInstance().execute(() -> {
				if (!closed && started && !answerSent) {
					answerSent = true;
					send(offer.id(), finalScore);
				}
			});
		}
	}

	private void unavailable() {
		if (!closed && result < 0) {
			send(offer.id(), Packets.PickupAnswer.UNAVAILABLE);
			closeAudio();
		}
	}

	private void closeAudio() {
		if (!closed) {
			closed = true;
			if (openingMic) {
				ChallengeSession.AUDIO.execute(() -> {
					Microphone.stop();
					engine.end();
				});
			}
		}
	}

	private static void send(long id, int score) {
		if (ClientPlatform.I.serverHasChannel(Packets.PickupAnswer.TYPE)) {
			ClientPlatform.I.sendToServer(new Packets.PickupAnswer(id, score));
		}
	}

	private static String reading(String word, String language) {
		if (word.isBlank()) {
			return "";
		}
		String reading = Romanizer.of(word, language);
		return reading == null || word.equals(reading) ? "" : reading;
	}

	private static void render(GuiGraphics graphics, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (current != null && mc.player != null && !mc.options.hideGui) {
			current.draw(graphics, mc.font);
		}
	}

	private void draw(GuiGraphics g, Font font) {
		int width = Math.min(PANEL_MAX_WIDTH, g.guiWidth() - 16);
		int left = (g.guiWidth() - width) / 2;
		int center = left + width / 2;
		int top = 10;
		String reading = route == Route.LOCAL ? localReading : serverReading;
		boolean choosing = route == Route.CHOOSE && result < 0 && !closed;
		var notice = choosing ? font.split(Component.translatable("sayitenglish.pickup.voice_notice"), width - 18)
				: List.<net.minecraft.util.FormattedCharSequence>of();
		int height = 50 + (reading.isBlank() ? 0 : 11)
				+ (choosing ? 23 + notice.size() * 10 : result < 0 && route != Route.SERVER && !closed ? 12 : 0)
				+ (canCancel() ? 12 : 0) + (started && result < 0 ? 5 : 0);
		int accent = switch (result) {
			case Packets.PickupStatus.PASSED -> 0xFF82DD9A;
			case Packets.PickupStatus.EXPIRED -> 0xFFF08A80;
			default -> 0xFFFFC94A;
		};
		g.fill(left, top, left + width, top + height, 0xE019202B);
		g.fill(left, top, left + width, top + 2, accent);
		g.renderItem(stack, left + 9, top + 7);
		ClientCompat.text(g, font, font.plainSubstrByWidth(subject, width - 39), left + 31, top + 11, 0xFFD8E1ED);
		int y = top + 26;
		line(g, font, word(), center, y, width, 0xFFFFFFFF);
		if (!reading.isBlank()) {
			y += 11;
			line(g, font, reading, center, y, width, 0xFFA8CBED);
		}
		y += 12;
		Component status = switch (result) {
			case Packets.PickupStatus.PASSED -> Component.translatable("sayitenglish.pickup.passed");
			case Packets.PickupStatus.EXPIRED -> Component.translatable("sayitenglish.pickup.expired");
			case Packets.PickupStatus.CANCELLED -> Component.translatable("sayitenglish.pickup.cancelled");
			default -> {
				if (closed) {
					yield Component.translatable("sayitenglish.pickup.hud_cancelling");
				}
				if (started) {
					yield Component.translatable("sayitenglish.pickup.time", (remainingTicks + 19) / 20, offer.passScore());
				}
				if (route == Route.SERVER) {
					yield Component.translatable("sayitenglish.pickup.voice_wait");
				}
				yield Component.translatable(openingMic ? "sayitenglish.pickup.microphone" : engine.statusKey());
			}
		};
		if (choosing) {
			line(g, font, Component.translatable("sayitenglish.pickup.hud_server",
					serverVoiceKey.getTranslatedKeyMessage()).getString(), center, y, width, accent);
			y += 11;
			line(g, font, localWord.isBlank() ? Component.translatable("sayitenglish.pickup.hud_no_local").getString()
					: Component.translatable("sayitenglish.pickup.hud_local", SayItClient.typeKeyName()).getString(),
					center, y, width, 0xFFD8E1ED);
			for (var noticeLine : notice) {
				y += 10;
				g.drawString(font, noticeLine, center - font.width(noticeLine) / 2, y, 0xFFBEC9D4, true);
			}
		} else {
			line(g, font, status.getString(), center, y, width, result >= 0 ? accent : 0xFFD8E1ED);
		}
		if (result < 0 && route != Route.SERVER && !closed) {
			y += 12;
			line(g, font, Component.translatable("sayitenglish.pickup.hud_play", SayItClient.listenKeyName())
					.getString(), center, y, width, 0xFFBEC9D4);
		}
		if (canCancel()) {
			y += 12;
			line(g, font, Component.translatable("sayitenglish.pickup.hud_cancel",
					cancelKey.getTranslatedKeyMessage()).getString(), center, y, width, 0xFFBEC9D4);
		}
		if (started && result < 0) {
			int barWidth = width - 16;
			int progress = barWidth * remainingTicks / Math.max(1, offer.seconds() * 20);
			g.fill(left + 8, top + height - 6, left + 8 + barWidth, top + height - 3, 0xFF3B4756);
			g.fill(left + 8, top + height - 6, left + 8 + progress, top + height - 3, accent);
		}
	}

	private static void line(GuiGraphics graphics, Font font, String text,
			int center, int y, int width, int color) {
		ClientCompat.centered(graphics, font, font.plainSubstrByWidth(text, width - 18), center, y, color);
	}
}
*///?}
