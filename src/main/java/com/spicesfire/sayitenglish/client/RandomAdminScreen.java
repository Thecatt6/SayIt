package com.spicesfire.sayitenglish.client;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.RandomChallengeRules;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/** Experimental server rule editor. The server checks authorization on every click. */
public final class RandomAdminScreen extends Screen {
	private static final int PAGE_SIZE = 8;
	private static Packets.RandomRulesReply pendingOpen;
	private final Packets.RandomRulesReply rules;
	private final Set<String> disabled;
	private final int page;

	private RandomAdminScreen(Packets.RandomRulesReply rules, int page) {
		super(Component.translatableWithFallback("sayitenglish.random.title", "Random challenge settings (experimental)"));
		this.rules = rules;
		this.disabled = rules.disabled().isEmpty() ? Set.of() : new HashSet<>(Arrays.asList(rules.disabled().split(",")));
		this.page = page;
	}

	/** The server replies only to an authorized player. Do not replace unrelated screens on a late reply. */
	public static void receive(Packets.RandomRulesReply rules) {
		Minecraft mc = Minecraft.getInstance();
		Screen screen = ClientCompat.currentScreen(mc);
		if (((screen == null || screen instanceof ChatScreen) && rules.open()) || screen instanceof RandomAdminScreen) {
			pendingOpen = null;
			int page = screen instanceof RandomAdminScreen current ? current.page : 0;
			ClientCompat.openScreen(mc, new RandomAdminScreen(rules, page));
		} else if (rules.open()) {
			pendingOpen = rules;
		}
	}

	static void tick(Minecraft mc) {
		if (pendingOpen != null && ClientCompat.currentScreen(mc) == null) {
			receive(pendingOpen);
		}
	}

	static void forget() {
		pendingOpen = null;
	}

	private static void send(int action, String value) {
		if (ClientPlatform.I.serverHasChannel(Packets.RandomRulesRequest.TYPE)) {
			ClientPlatform.I.sendToServer(new Packets.RandomRulesRequest(action, value));
		}
	}

	@Override
	protected void init() {
		int x = width / 2 - 150;
		int top = Math.max(24, height / 2 - 105);
		addRenderableWidget(Button.builder(Component.literal("-"), b -> send(2,
				Integer.toString(Math.max(RandomChallengeRules.MIN_SECONDS, rules.seconds() - 1))))
				.bounds(x, top, 25, 20).build());
		addRenderableWidget(Button.builder(Component.literal("+"), b -> send(2,
				Integer.toString(Math.min(RandomChallengeRules.MAX_SECONDS, rules.seconds() + 1))))
				.bounds(x + 125, top, 25, 20).build());
		addRenderableWidget(Button.builder(Component.literal("-"), b -> send(3,
				Integer.toString(Math.max(RandomChallengeRules.MIN_SCORE, rules.passScore() - 5))))
				.bounds(x + 155, top, 25, 20).build());
		addRenderableWidget(Button.builder(Component.literal("+"), b -> send(3,
				Integer.toString(Math.min(RandomChallengeRules.MAX_SCORE, rules.passScore() + 5))))
				.bounds(x + 275, top, 25, 20).build());
		int start = page * PAGE_SIZE;
		for (int i = 0; i < PAGE_SIZE && start + i < Languages.ALL.size(); i++) {
			var lang = Languages.ALL.get(start + i);
			int column = i % 2, row = i / 2;
			String label = (disabled.contains(lang.code()) ? "[ ] " : "[x] ") + lang.selfName();
			addRenderableWidget(Button.builder(Component.literal(label), b -> send(1, lang.code()))
					.bounds(x + column * 152, top + 27 + row * 22, 148, 20).build());
		}
		int last = (Languages.ALL.size() - 1) / PAGE_SIZE;
		if (page > 0) {
			addRenderableWidget(Button.builder(Component.literal("<"), b -> ClientCompat.openScreen(minecraft, new RandomAdminScreen(rules, page - 1)))
					.bounds(x, top + 118, 45, 20).build());
		}
		if (page < last) {
			addRenderableWidget(Button.builder(Component.literal(">"), b -> ClientCompat.openScreen(minecraft, new RandomAdminScreen(rules, page + 1)))
					.bounds(x + 255, top + 118, 45, 20).build());
		}
		boolean unlockControl = rules.permanentUnlocks() != null;
		boolean assets = false;
		//? if fabric && >=1.21.5 && <1.21.6 {
		/*assets = unlockControl && ClientPlatform.I.serverHasChannel(Packets.PickupAssetQuery.TYPE);
		if (assets) {
			addRenderableWidget(Button.builder(Component.translatable("sayitenglish.assets.button"),
					b -> ClientCompat.openScreen(minecraft, new PickupAssetAdminScreen(this)))
					.bounds(x + 152, top + 165, 94, 20).build());
		}
		*///?}
		int ruleY = top + (unlockControl ? 142 : 165);
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(x + (assets ? 250 : unlockControl ? 152 : 90), top + (unlockControl ? 165 : 142),
						assets ? 50 : unlockControl ? 148 : 120, 20).build());
		if (rules.pickup() != null) {
			var label = Component.translatable("sayitenglish.random.pickup",
					Component.translatable(rules.pickup() ? "options.on" : "options.off"));
			addRenderableWidget(Button.builder(label, b -> send(4, Boolean.toString(!rules.pickup())))
					.bounds(rules.serverRecognition() == null ? x + 40 : x, ruleY,
							rules.serverRecognition() == null ? 220 : 148, 20).build());
		}
		if (rules.serverRecognition() != null) {
			var label = Component.translatable("sayitenglish.random.server_voice",
					Component.translatable(rules.serverRecognition() ? "options.on" : "options.off"));
			addRenderableWidget(Button.builder(label, b -> send(5, Boolean.toString(!rules.serverRecognition())))
					.bounds(x + 152, ruleY, 148, 20).build());
		}
		if (unlockControl) {
			String key = rules.permanentUnlocks() ? "sayitenglish.random.unlock_permanent" : "sayitenglish.random.unlock_every";
			addRenderableWidget(Button.builder(Component.translatable(key), b -> send(6, Boolean.toString(!rules.permanentUnlocks())))
					.bounds(x, top + 165, 148, 20).build());
		}
	}

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	//? if >=26.1 {
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(g, mouseX, mouseY, partialTick);
	//?} elif >=1.20.2 {
	/*public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
	*///?} else {
	/*public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		this.renderBackground(g);
		super.render(g, mouseX, mouseY, partialTick);
	*///?}
		int x = width / 2 - 150;
		int top = Math.max(24, height / 2 - 105);
		ClientCompat.centered(g, font, title.getString(), width / 2, top - 18, 0xFFFFC94A);
		if (rules.pickup() == null) {
			ClientCompat.centered(g, font, Component.translatableWithFallback("sayitenglish.random.inactive",
					"Not active in gameplay yet").getString(), width / 2, top + 168, 0xFFFFAA55);
		}
		ClientCompat.centered(g, font, rules.seconds() + " s", x + 75, top + 6, 0xFFFFFFFF);
		ClientCompat.centered(g, font, rules.passScore() + "%", x + 215, top + 6, 0xFFFFFFFF);
		ClientCompat.centered(g, font, (page + 1) + " / " + ((Languages.ALL.size() - 1) / PAGE_SIZE + 1),
				width / 2, top + 123, 0xFFFFFFFF);
	}
}
