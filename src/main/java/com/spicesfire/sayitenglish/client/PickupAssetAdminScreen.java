package com.spicesfire.sayitenglish.client;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.util.Locale;

import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.PickupAssetStatus;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class PickupAssetAdminScreen extends Screen {
	private static final int ROW_HEIGHT = 14;
	private static long sequence;
	private final Screen parent;
	private String search = "";
	private int playerIndex, playerCount, page, refresh;
	private long request;
	private Packets.PickupAssetView view;
	private Button previousPlayer, nextPlayer, previousPage, nextPage;
	private int left, right, rowTop, rows, footer;

	PickupAssetAdminScreen(Screen parent) {
		super(label("title"));
		this.parent = parent;
	}

	static void receive(Packets.PickupAssetView view) {
		if (ClientCompat.currentScreen(Minecraft.getInstance()) instanceof PickupAssetAdminScreen screen
				&& screen.request == view.request()) {
			screen.view = view;
			screen.playerIndex = view.playerIndex();
			screen.playerCount = view.players();
			screen.page = Math.min(screen.page, screen.lastPage());
			screen.updateButtons();
		}
	}

	@Override
	protected void init() {
		int panelWidth = Math.min(364, width - 16);
		left = (width - panelWidth) / 2;
		right = left + panelWidth;
		rowTop = 90;
		footer = height - 27;
		rows = Math.max(1, (footer - rowTop - 5) / ROW_HEIGHT);

		EditBox playerSearch = new EditBox(font, left, 25, panelWidth, 20, label("search"));
		playerSearch.setMaxLength(16);
		playerSearch.setHint(label("search"));
		playerSearch.setValue(search);
		playerSearch.setResponder(value -> {
			search = value;
			playerCount = 0;
			select(0);
		});
		addRenderableWidget(playerSearch);
		previousPlayer = arrow("<", left, 50, () -> select(playerIndex - 1));
		nextPlayer = arrow(">", right - 24, 50, () -> select(playerIndex + 1));
		previousPage = arrow("<", left, footer, () -> changePage(-1));
		nextPage = arrow(">", left + 92, footer, () -> changePage(1));
		addRenderableWidget(Button.builder(Component.translatable("gui.back"), button -> onClose())
				.bounds(right - 86, footer, 86, 20).build());
		page = Math.min(page, lastPage());
		updateButtons();
	}

	private Button arrow(String text, int x, int y, Runnable onPress) {
		return addRenderableWidget(Button.builder(Component.literal(text), button -> onPress.run())
				.bounds(x, y, 24, 20).build());
	}

	private void select(int index) {
		playerIndex = index;
		page = 0;
		view = null;
		request = 0;
		refresh = 0;
		updateButtons();
	}

	private int lastPage() {
		return view == null || view.languages().isEmpty() ? 0 : (view.languages().size() - 1) / rows;
	}

	private void changePage(int change) {
		page = Math.max(0, Math.min(lastPage(), page + change));
		updateButtons();
	}

	private void updateButtons() {
		previousPlayer.active = playerIndex > 0;
		nextPlayer.active = playerIndex + 1 < playerCount;
		previousPage.active = page > 0;
		nextPage.active = page < lastPage();
	}

	@Override
	public void tick() {
		if (refresh-- <= 0 && ClientPlatform.I.serverHasChannel(Packets.PickupAssetQuery.TYPE)) {
			refresh = 39;
			request = ++sequence;
			ClientPlatform.I.sendToServer(new Packets.PickupAssetQuery(request, playerIndex, search));
		}
	}

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void onClose() {
		ClientCompat.openScreen(minecraft, parent);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		ClientCompat.centered(graphics, font, title.getString(), width / 2, 10, 0xFFFFC94A);
		if (view != null && !view.name().isEmpty()) {
			var heading = label("player", view.name(), playerIndex + 1, playerCount);
			ClientCompat.centered(graphics, font, heading.getString(), width / 2, 56, 0xFFFFFFFF);
		}
		if (view == null || view.state() != Packets.PickupAssetView.REPORTED) {
			ClientCompat.centered(graphics, font, detail().getString(), width / 2, rowTop + 8, 0xFFDBCFC0);
			return;
		}
		int column = (right - left) / 3;
		graphics.fill(left, rowTop - 14, right, rowTop, 0xE02E3440);
		draw(graphics, label("language"), left, rowTop - 11, column, 0xFFFFFFFF);
		draw(graphics, label("model"), left + column, rowTop - 11, column, 0xFFFFFFFF);
		draw(graphics, label("voice"), left + column * 2, rowTop - 11, column, 0xFFFFFFFF);

		int start = page * rows;
		for (int index = start; index < Math.min(view.languages().size(), start + rows); index++) {
			var language = view.languages().get(index);
			int y = rowTop + (index - start) * ROW_HEIGHT;
			graphics.fill(left, y, right, y + ROW_HEIGHT, index % 2 == 0 ? 0xD01C2330 : 0xD0242C3B);
			draw(graphics, Component.translatableWithFallback("sayitenglish.lang." + language.code(),
					Languages.of(language.code()).selfName()), left, y + 3, column, 0xFFFFFFFF);
			drawStatus(graphics, language.model(), left + column, y + 3, column);
			drawStatus(graphics, language.voice(), left + column * 2, y + 3, column);
		}
		ClientCompat.centered(graphics, font, (page + 1) + " / " + (lastPage() + 1), left + 58, footer + 6, 0xFFFFFFFF);
	}

	private Component detail() {
		return label(view == null ? "loading" : switch (view.state()) {
			case Packets.PickupAssetView.WAITING -> "waiting";
			case Packets.PickupAssetView.OLD_CLIENT -> "old_client";
			case Packets.PickupAssetView.INACTIVE -> "inactive";
			case Packets.PickupAssetView.NO_MATCH -> "no_match";
			case Packets.PickupAssetView.DENIED -> "denied";
			default -> "loading";
		});
	}

	private void drawStatus(GuiGraphics graphics, PickupAssetStatus status, int x, int y, int width) {
		var text = status.percent() >= 0 ? label("progress", status.percent())
				: label("status." + status.stage().name().toLowerCase(Locale.ROOT));
		int color = switch (status.stage()) {
			case READY -> 0xFF9CE0AE;
			case DOWNLOADING -> 0xFF82D9FA;
			case QUEUED -> 0xFFF9D388;
			case FAILED -> 0xFFFFA29B;
			default -> 0xFFD4D9E3;
		};
		draw(graphics, text, x, y, width, color);
	}

	private void draw(GuiGraphics graphics, Component text, int x, int y, int width, int color) {
		graphics.drawString(font, font.plainSubstrByWidth(text.getString(), width - 10), x + 5, y, color);
	}

	private static Component label(String key, Object... args) {
		return Component.translatable("sayitenglish.assets." + key, args);
	}
}
*///?}
