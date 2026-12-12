package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.util.TreeSet;

import com.spicesfire.sayitenglish.platform.Platform;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/** Server-side authorization and persistence for the experimental settings menu. */
public final class RandomAdmin {
	private RandomAdmin() { }

	private static RandomRulesStore store(ServerPlayer player) {
		return new RandomRulesStore(ChallengeManager.server(player).getWorldPath(LevelResource.ROOT)
				.resolve(SayIt.MOD_ID).resolve("random-challenge.properties"));
	}

	public static void open(ServerPlayer player) {
		handle(new Packets.RandomRulesRequest(0, ""), player);
	}

	public static void handle(Packets.RandomRulesRequest request, ServerPlayer player) {
		// Validate each packet: hiding a menu is never an authorization check.
		if (!ChallengeManager.isOp(player)) {
			player.sendSystemMessage(Component.literal("Only administrators can change random challenge settings."));
			return;
		}
		if (!Platform.I.canSendTo(player, Packets.RandomRulesReply.TYPE)) {
			player.sendSystemMessage(Component.literal("The experimental settings menu requires the matching client mod."));
			return;
		}
		try {
			RandomRulesStore store = store(player);
			RandomChallengeRules rules = store.load();
			RandomChallengeRules updated = switch (request.action()) {
				case 0 -> rules;
				case 1 -> rules.withLanguage(request.value(), rules.disabledLanguages().contains(request.value()));
				case 2 -> new RandomChallengeRules(Integer.parseInt(request.value()), rules.passScore(),
						rules.allowServerRecognition(), rules.disabledLanguages());
				case 3 -> new RandomChallengeRules(rules.seconds(), Integer.parseInt(request.value()),
						rules.allowServerRecognition(), rules.disabledLanguages());
				default -> throw new IllegalArgumentException("Unknown action");
			};
			if (request.action() != 0) {
				store.save(updated);
			}
			Platform.I.sendToPlayer(player, new Packets.RandomRulesReply(updated.seconds(), updated.passScore(),
					String.join(",", new TreeSet<>(updated.disabledLanguages())), request.action() == 0));
		} catch (IOException | IllegalArgumentException e) {
			SayIt.LOGGER.warn("Could not update random challenge settings: {}", e.toString());
			player.sendSystemMessage(Component.literal("Could not update random challenge settings: " + e.getMessage()));
		}
	}
}
