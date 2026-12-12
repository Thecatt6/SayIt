package com.spicesfire.sayitenglish;

import com.spicesfire.sayitenglish.client.ChallengeSession;
import com.spicesfire.sayitenglish.client.DownloadAsk;
import com.spicesfire.sayitenglish.client.RandomAdminScreen;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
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
			context.runOnClient(mc -> {
				Button toggle = mc.screen.children().stream()
						.filter(Button.class::isInstance)
						.map(Button.class::cast)
						.filter(button -> button.getMessage().getContents() instanceof TranslatableContents text
								&& text.getKey().equals("sayitenglish.random.pickup"))
						.findFirst()
						.orElseThrow(() -> new AssertionError("Random pickup toggle is missing from the admin screen"));
				toggle.onPress();
			});
			context.waitTicks(10);
			context.setScreen(() -> null);

			server.runOnServer(instance -> {
				var player = instance.getPlayerList().getPlayers().getFirst();
				if (!RandomAdmin.rules(player).pickupChallenges()) {
					throw new AssertionError("The server did not apply the admin toggle");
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
			// A fresh test client has no speech models. A rejected offer must return the entire stack.
			context.waitFor(mc -> mc.player != null && mc.player.getInventory().countItem(Items.DIAMOND) == 3, 100);
		}
	}
}
