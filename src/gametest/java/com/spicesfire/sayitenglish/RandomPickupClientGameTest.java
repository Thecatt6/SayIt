package com.spicesfire.sayitenglish;

import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

import com.spicesfire.sayitenglish.client.ChallengeSession;
import com.spicesfire.sayitenglish.client.DownloadAsk;
import com.spicesfire.sayitenglish.client.RandomAdminScreen;
import com.spicesfire.sayitenglish.client.PickupHudGameTest;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class RandomPickupClientGameTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			Config.get().engine = "typing";
			Config.get().ttsEngine = "system";
			Config.get().guideSeen = true;
			Config.get().joinTips = false;
		});
		try (var world = context.worldBuilder().create()) {
			var server = world.getServer();
			server.runCommand("gamemode survival @a");
			server.runOnServer(instance -> {
				var player = instance.getPlayerList().getPlayers().getFirst();
				instance.getPlayerList().op(player.getGameProfile());
				if (!SayIt.gamemaster(player.createCommandSourceStack())) {
					throw new AssertionError("The test player does not have permission to change world rules");
				}
			});
			context.runOnClient(mc -> {
				ChallengeSession.askLanguage = false;
				DownloadAsk.reset();
				mc.setScreen(null);
			});
			context.waitTicks(2);
			context.runOnClient(mc -> mc.getConnection().sendCommand("sayitenglish random_settings"));
			context.waitForScreen(RandomAdminScreen.class);
			click(context, "sayitenglish.random.pickup");
			context.waitTicks(10);
			click(context, "sayitenglish.random.server_voice");
			context.waitTicks(10);
			click(context, "sayitenglish.random.unlock_every");
			context.waitTicks(10);
			verifyDownloadPanel(context);
			context.runOnClient(mc -> mc.setScreen(null));
			PickupHudGameTest.verify(context);
			context.runOnClient(mc -> {
				mc.setScreen(new InventoryScreen(mc.player));
				ClientPlayNetworking.unregisterReceiver(Packets.PickupOffer.TYPE.channel());
				ClientPlayNetworking.registerReceiver(Packets.PickupOffer.TYPE.type(), (offer, ignored) ->
						ClientPlayNetworking.send(new Packets.PickupAnswer(offer.id(), Packets.PickupAnswer.UNAVAILABLE)));
			});

			server.runOnServer(instance -> {
				var player = instance.getPlayerList().getPlayers().getFirst();
				var rules = RandomAdmin.rules(player);
				if (!rules.pickupChallenges() || !rules.allowServerRecognition() || !rules.permanentUnlocks()) {
					throw new AssertionError("The server did not apply the admin toggles");
				}
				ItemStack stack = new ItemStack(Items.DIAMOND, 3);
				ItemEntity entity = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), stack);
				entity.setNoPickUpDelay();
				player.level().addFreshEntity(entity);
				entity.playerTouch(player);
				if (!RandomPickup.held(entity) || player.getInventory().contains(stack)) {
					throw new AssertionError("The item was not reserved at pickup");
				}
			});
			// An unavailable recognizer releases the held stack without penalty.
			context.waitFor(mc -> mc.player != null && mc.player.getInventory().countItem(Items.DIAMOND) == 3, 100);
			context.runOnClient(mc -> {
				mc.setScreen(null);
				ClientPlayNetworking.unregisterReceiver(Packets.PickupOffer.TYPE.channel());
				ClientPlayNetworking.registerReceiver(Packets.PickupOffer.TYPE.type(), (offer, ignored) -> {
					ClientPlayNetworking.send(new Packets.PickupAnswer(offer.id(), Packets.PickupAnswer.READY));
					ClientPlayNetworking.send(new Packets.PickupAnswer(offer.id(), 100));
				});
			});
			server.runOnServer(instance -> {
				var player = instance.getPlayerList().getPlayers().getFirst();
				if (!RandomPickup.held(touchGold(player))) {
					throw new AssertionError("New gold pickup must be challenged");
				}
			});
			context.waitFor(mc -> mc.player.getInventory().countItem(Items.GOLD_INGOT) == 1, 100);
			server.runOnServer(instance -> {
				var player = instance.getPlayerList().getPlayers().getFirst();
				RandomPickup.leave(player); // clear the in-memory cache to verify the persisted unlock
				if (!touchGold(player).isRemoved() || player.getInventory().countItem(Items.GOLD_INGOT) != 2) {
					throw new AssertionError("A learned item was challenged again");
				}
			});
		}
		rejectNonAdminOnDedicatedServer(context);
	}

	private static ItemEntity touchGold(net.minecraft.server.level.ServerPlayer player) {
		var entity = new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.GOLD_INGOT));
		entity.setNoPickUpDelay();
		player.level().addFreshEntity(entity);
		entity.playerTouch(player);
		return entity;
	}

	private static void verifyDownloadPanel(ClientGameTestContext context) {
		click(context, "sayitenglish.assets.button");
		context.waitFor(mc -> mc.screen != null && mc.screen.getTitle().getContents() instanceof TranslatableContents text
				&& text.getKey().equals("sayitenglish.assets.title"), 100);
		var response = new AtomicReference<Packets.PickupAssetView>();
		context.runOnClient(mc -> {
			ClientPlayNetworking.unregisterReceiver(Packets.PickupAssetView.TYPE.channel());
			ClientPlayNetworking.registerReceiver(Packets.PickupAssetView.TYPE.type(), (view, ignored) -> response.set(view));
		});
		context.waitFor(mc -> {
			var view = response.get();
			return view != null && view.state() == Packets.PickupAssetView.REPORTED
					&& view.name().equals(mc.player.getGameProfile().getName()) && view.players() == 1
					&& view.languages().stream().anyMatch(language -> language.code().equals("en")
							&& language.model().stage() != PickupAssetStatus.Stage.UNKNOWN);
		}, 160);
	}

	private static void click(ClientGameTestContext context, String key) {
		context.runOnClient(mc -> {
			Button toggle = mc.screen.children().stream()
					.filter(Button.class::isInstance)
					.map(Button.class::cast)
					.filter(button -> button.getMessage().getContents() instanceof TranslatableContents text
							&& text.getKey().equals(key))
					.findFirst()
					.orElseThrow(() -> new AssertionError("Missing admin button " + key));
			toggle.onPress();
		});
	}

	private static void rejectNonAdminOnDedicatedServer(ClientGameTestContext context) {
		context.runOnClient(mc -> Config.get().guideSeen = false);
		var properties = new Properties();
		properties.setProperty("server-ip", "127.0.0.1");
		properties.setProperty("online-mode", "false");
		try (var server = context.worldBuilder().createServer(properties); var connection = server.connect()) {
			context.waitTicks(12);
			context.runOnClient(mc -> {
				if (mc.screen != null || ChallengeSession.askLanguage) {
					throw new AssertionError("A dedicated server must not show the first-join screens");
				}
			});
			boolean previous = server.computeOnServer(instance -> {
				var player = instance.getPlayerList().getPlayers().getFirst();
				// Fabric's test connection grants operator privileges to its test player.
				instance.getPlayerList().setAllowCommandsForAllPlayers(false);
				instance.getPlayerList().deop(player.getGameProfile());
				if (SayIt.gamemaster(player.createCommandSourceStack())) {
					throw new AssertionError("The test player still has operator privileges");
				}
				return RandomAdmin.rules(player).allowServerRecognition();
			});
			context.runOnClient(mc -> ClientPlatform.I.sendToServer(new Packets.RandomRulesRequest(5, Boolean.toString(!previous))));
			var response = new AtomicReference<Packets.PickupAssetView>();
			context.runOnClient(mc -> {
				ClientPlayNetworking.unregisterReceiver(Packets.PickupAssetView.TYPE.channel());
				ClientPlayNetworking.registerReceiver(Packets.PickupAssetView.TYPE.type(), (view, ignored) -> response.set(view));
				ClientPlatform.I.sendToServer(new Packets.PickupAssetQuery(1, 0, ""));
			});
			context.waitFor(mc -> {
				var view = response.get();
				return view != null && view.state() == Packets.PickupAssetView.DENIED
						&& view.players() == 0 && view.name().isEmpty() && view.languages().isEmpty();
			}, 100);
			context.waitTicks(10);
			server.runOnServer(instance -> {
				var player = instance.getPlayerList().getPlayers().getFirst();
				if (RandomAdmin.rules(player).allowServerRecognition() != previous) {
					throw new AssertionError("A normal player can change the server recognition rules");
				}
			});
		}
	}
}
