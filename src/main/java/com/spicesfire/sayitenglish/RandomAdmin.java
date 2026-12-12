package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.util.TreeSet;
import java.util.WeakHashMap;

import com.spicesfire.sayitenglish.platform.Platform;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/** Server-side authorization and persistence for the experimental settings menu. */
public final class RandomAdmin {
	private static final WeakHashMap<MinecraftServer, RandomChallengeRules> RULES = new WeakHashMap<>();

	private RandomAdmin() { }

	private static RandomRulesStore store(ServerPlayer player) {
		return new RandomRulesStore(ChallengeManager.server(player).getWorldPath(LevelResource.ROOT)
				.resolve(SayIt.MOD_ID).resolve("random-challenge.properties"));
	}

	static RandomChallengeRules rules(ServerPlayer player) {
		return RULES.computeIfAbsent(ChallengeManager.server(player), server -> {
			try {
				return store(player).load();
			} catch (IOException e) {
				SayIt.LOGGER.warn("Could not load pickup challenge settings: {}", e.toString());
				return RandomChallengeRules.defaults();
			}
		});
	}

	public static void open(ServerPlayer player) {
		handle(new Packets.RandomRulesRequest(0, ""), player);
	}

	public static void handle(Packets.RandomRulesRequest request, ServerPlayer player) {
		// Validate each packet: hiding a menu is never an authorization check.
		if (!SayIt.gamemaster(player.createCommandSourceStack())) {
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
			boolean supportsPickup = false;
			boolean supportsVoice = false;
			//? if fabric && >=1.21.5 && <1.21.6 {
			/*supportsPickup = Platform.I.canSendTo(player, Packets.PickupStatus.TYPE);
			supportsVoice = supportsPickup && Platform.I.canSendTo(player, Packets.PickupVoiceOffer.TYPE);
			*///?}
			RandomChallengeRules updated = switch (request.action()) {
				case 0 -> rules;
				case 1 -> rules.withLanguage(request.value(), rules.disabledLanguages().contains(request.value()));
				case 2 -> new RandomChallengeRules(Integer.parseInt(request.value()), rules.passScore(),
						rules.allowServerRecognition(), rules.disabledLanguages(), rules.pickupChallenges());
				case 3 -> new RandomChallengeRules(rules.seconds(), Integer.parseInt(request.value()),
						rules.allowServerRecognition(), rules.disabledLanguages(), rules.pickupChallenges());
				case 4 -> {
					if (!supportsPickup || !request.value().equals("true") && !request.value().equals("false")) {
						throw new IllegalArgumentException("Invalid pickup mode");
					}
					yield new RandomChallengeRules(rules.seconds(), rules.passScore(), rules.allowServerRecognition(),
							rules.disabledLanguages(), Boolean.parseBoolean(request.value()));
				}
				case 5 -> {
					if (!supportsVoice || !request.value().equals("true") && !request.value().equals("false")) {
						throw new IllegalArgumentException("Invalid server recognition setting");
					}
					yield new RandomChallengeRules(rules.seconds(), rules.passScore(), Boolean.parseBoolean(request.value()),
							rules.disabledLanguages(), rules.pickupChallenges());
				}
				default -> throw new IllegalArgumentException("Unknown action");
			};
			if (request.action() != 0) {
				store.save(updated);
			}
			RULES.put(ChallengeManager.server(player), updated);
			Platform.I.sendToPlayer(player, new Packets.RandomRulesReply(updated.seconds(), updated.passScore(),
					String.join(",", new TreeSet<>(updated.disabledLanguages())), request.action() == 0,
					supportsPickup ? updated.pickupChallenges() : null,
					supportsVoice ? updated.allowServerRecognition() : null));
		} catch (IOException | IllegalArgumentException e) {
			SayIt.LOGGER.warn("Could not update random challenge settings: {}", e.toString());
			player.sendSystemMessage(Component.literal("Could not update random challenge settings: " + e.getMessage()));
		}
	}
}
