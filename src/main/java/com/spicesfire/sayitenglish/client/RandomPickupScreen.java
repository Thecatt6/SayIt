package com.spicesfire.sayitenglish.client;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.util.List;

import com.spicesfire.sayitenglish.ChallengeManager;
import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.Scorer;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class RandomPickupScreen extends Screen {
	private final Packets.PickupOffer offer;
	private final Item item;
	private final Languages.Lang language;
	private final String localWord;
	private final String serverWord;
	private final List<String> alternatives;
	private final SpeechEngine engine;
	private enum Route { CHOOSE, LOCAL, SERVER }
	private Route route;
	private boolean openingMic;
	private boolean readySent;
	private boolean answerSent;
	private volatile boolean closed;
	private volatile long lastAudio;
	private volatile boolean inputSeen;
	private int remainingTicks;
	private int result = -1;
	private int resultTicks;

	private RandomPickupScreen(Packets.PickupOffer offer, Item item, Languages.Lang language,
			String localWord, String serverWord, List<String> alternatives) {
		super(Component.translatable("sayitenglish.pickup.title"));
		this.offer = offer;
		this.item = item;
		this.language = language;
		this.localWord = localWord;
		this.serverWord = serverWord;
		this.alternatives = alternatives;
		this.engine = SpeechEngine.forConfig("offline", language.code());
		this.route = serverWord.isBlank() ? Route.LOCAL : Route.CHOOSE;
	}

	static void open(Packets.PickupOffer offer) {
		open(offer, "");
	}

	static void openVoice(Packets.PickupVoiceOffer offer) {
		open(offer.pickup(), offer.word());
	}

	private static void open(Packets.PickupOffer offer, String serverWord) {
		Minecraft mc = Minecraft.getInstance();
		Screen current = ClientCompat.currentScreen(mc);
		Item item = ChallengeManager.item(offer.item());
		Languages.Lang language = Languages.of(offer.language());
		if (item == null || !Languages.known(offer.language()) || !language.offline()
				|| (current != null && !(current instanceof RandomPickupScreen))) {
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
		ChallengeSession.stop();
		ClientCompat.openScreen(mc, new RandomPickupScreen(offer, item, language, target, serverWord, alternatives));
	}

	static void receive(Packets.PickupStatus packet) {
		Minecraft mc = Minecraft.getInstance();
		if (!(ClientCompat.currentScreen(mc) instanceof RandomPickupScreen screen) || screen.offer.id() != packet.id()) {
			return;
		}
		if (packet.status() == Packets.PickupStatus.STARTED) {
			screen.readySent = true;
			screen.remainingTicks = screen.offer.seconds() * 20;
			return;
		}
		screen.result = packet.status();
		screen.resultTicks = 32;
		screen.closeAudio();
	}

	@Override
	protected void init() {
		int x = width / 2, y = height / 2;
		addRenderableWidget(Button.builder(Component.literal("▶"), button -> Speaker.say(word(), language.code()))
				.bounds(x - 25, y + 42, 50, 20)
				.tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("sayitenglish.pickup.play")))
				.build()).active = route != Route.SERVER;
		if (route == Route.CHOOSE) {
			addRenderableWidget(Button.builder(Component.translatable("sayitenglish.pickup.use_server"), b -> {
				select(Route.SERVER);
				send(offer.id(), Packets.PickupAnswer.USE_SERVER_VOICE);
			}).bounds(x - 146, y + 68, 142, 20)
					.tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("sayitenglish.pickup.voice_notice")))
					.build());
			addRenderableWidget(Button.builder(Component.translatable("sayitenglish.pickup.use_local"),
					b -> select(Route.LOCAL)).bounds(x + 4, y + 68, 142, 20).build()).active = !localWord.isBlank();
		}
	}

	private void select(Route selected) {
		route = selected;
		clearWidgets();
		init();
	}

	private String word() {
		return route == Route.LOCAL ? localWord : serverWord;
	}

	@Override
	public void tick() {
		if (result >= 0) {
			if (--resultTicks <= 0) {
				onClose();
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
		if (!openingMic) {
			engine.prepare(language.code());
			Piper.prepare(language.code());
			if (engine.ready()) {
				openingMic = true;
				ChallengeSession.AUDIO.execute(this::openMicrophone);
			} else if (List.of("sayitenglish.hud.vosk_failed", "sayitenglish.hud.vosk_unsupported", "sayitenglish.hud.download_failed",
					"sayitenglish.hud.model_ask").contains(engine.statusKey())) {
				unavailable();
			}
		} else if (!readySent && inputSeen && !Microphone.deadSilent) {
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
				if (!closed && readySent && !answerSent) {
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

	@Override
	public void removed() {
		unavailable();
		closeAudio();
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return route == Route.SERVER || !readySent || result >= 0;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		int x = width / 2;
		int y = height / 2;
		String target = word();
		ClientCompat.centered(g, font, title.getString(), x, y - 64, 0xFFFFC94A);
		String subject = Component.translatable("sayitenglish.pickup.subject",
				offer.count(), new ItemStack(item).getHoverName(), language.selfName()).getString();
		ClientCompat.centered(g, font, subject, x, y - 42, 0xFFFFFFFF);
		ClientCompat.centered(g, font, target, x, y - 18, 0xFFFFFFFF);
		String reading = Romanizer.of(target, language.code());
		if (reading != null && !reading.isBlank() && !reading.equals(target)) {
			ClientCompat.centered(g, font, reading, x, y - 5, 0xFFBEC9D4);
		}
		Component status = switch (result) {
			case Packets.PickupStatus.PASSED -> Component.translatable("sayitenglish.pickup.passed");
			case Packets.PickupStatus.EXPIRED -> Component.translatable("sayitenglish.pickup.expired");
			case Packets.PickupStatus.CANCELLED -> Component.translatable("sayitenglish.pickup.cancelled");
			default -> {
				if (route == Route.CHOOSE) {
					yield Component.translatable("sayitenglish.pickup.voice_choice");
				}
				if (readySent) {
					yield Component.translatable("sayitenglish.pickup.time", (remainingTicks + 19) / 20, offer.passScore());
				}
				if (route == Route.SERVER) {
					yield Component.translatable("sayitenglish.pickup.voice_wait");
				}
				yield Component.translatable(openingMic ? "sayitenglish.pickup.microphone" : engine.statusKey());
			}
		};
		ClientCompat.centered(g, font, status.getString(), x, y + 20, 0xFFBEC9D4);
	}
}
*///?}
