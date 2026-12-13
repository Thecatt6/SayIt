package com.spicesfire.sayitenglish.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.spicesfire.sayitenglish.Packets;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

public final class PickupHudGameTest {
	private PickupHudGameTest() { }

	public static void verify(ClientGameTestContext context) {
		long id = 100_000;
		context.runOnClient(mc -> {
			var offer = new Packets.PickupOffer(id, "minecraft:diamond", 1, "en", 20, 70);
			// A server-voice offer makes the prompt visible without starting a microphone on the test runner.
			RandomPickupHud.openVoice(new Packets.PickupVoiceOffer(offer, "Diamond"));
			ChallengeSession.start(new Packets.Challenge(1000, "sentence", "rain", "", 15, 70));
			if (!RandomPickupHud.visible() || mc.screen != null || ChallengeSession.current != null) {
				throw new AssertionError("The pickup HUD must open without a screen or a legacy challenge");
			}
		});
		var initial = context.computeOnClient(mc -> mc.player.position());
		context.getInput().holdKeyFor(InputConstants.KEY_W, 10);
		context.runOnClient(mc -> {
			if (!RandomPickupHud.visible() || mc.screen != null || mc.player.position().distanceToSqr(initial) < 0.1) {
				throw new AssertionError("The player could not move while the pickup prompt was visible");
			}
			var inventory = new InventoryScreen(mc.player);
			mc.setScreen(inventory);
			RandomPickupHud.receive(new Packets.PickupStatus(id, Packets.PickupStatus.CANCELLED));
			if (mc.screen != inventory) {
				throw new AssertionError("The pickup result replaced the inventory");
			}
			RandomPickupHud.leave();
			mc.setScreen(null);
		});
	}
}
