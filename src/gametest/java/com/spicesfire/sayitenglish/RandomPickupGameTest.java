package com.spicesfire.sayitenglish;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import javax.sound.sampled.AudioSystem;

import com.spicesfire.sayitenglish.speech.PickupSpeech;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

public final class RandomPickupGameTest {
	@GameTest
	public void expiryOnlyConsumesTheReservedCount(GameTestHelper test) {
		var player = test.makeMockPlayer(GameType.SURVIVAL);
		var inventory = player.getInventory();
		var item = test.spawnItem(Items.DIAMOND, new BlockPos(1, 2, 1));
		var stack = new ItemStack(Items.DIAMOND, 5);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal("Test diamonds"));
		item.setItem(stack);

		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			inventory.setItem(i, new ItemStack(Items.DIRT, 64));
		}
		inventory.setItem(0, stack.copyWithCount(62));
		int amount = RandomPickup.capacity(inventory, stack);
		test.assertValueEqual(amount, 2, Component.literal("Only two diamonds fit"));
		RandomPickup.consume(item, amount);
		test.assertTrue(ItemStack.matches(item.getItem(), stack.copyWithCount(3)),
				Component.literal("The surviving three diamonds keep the custom name"));
		test.assertValueEqual(inventory.getItem(0).getCount(), 62, Component.literal("Expiry leaves inventory alone"));
		test.succeed();
	}

	@GameTest
	public void reservedEntityBlocksVanillaPickupUntilRelease(GameTestHelper test) {
		var owner = test.makeMockServerPlayerInLevel();
		var other = test.makeMockPlayer(GameType.SURVIVAL);
		var position = new BlockPos(1, 2, 1);
		var item = test.spawnItem(Items.DIAMOND, position);
		item.setNoPickUpDelay();
		RandomPickup.hold(item, owner, 1, RandomChallengeRules.defaults(), "en");
		try {
			test.assertTrue(item.hasPickUpDelay(), Component.literal("Mobs see a pickup delay for the reserved entity"));
			test.assertFalse(HopperBlockEntity.addItem(new SimpleContainer(5), item),
					Component.literal("Hoppers cannot transfer a reserved item"));
			item.playerTouch(other);
			test.assertFalse(item.isRemoved(), Component.literal("A second player cannot take the reserved entity"));
			test.assertFalse(other.getInventory().contains(new ItemStack(Items.DIAMOND)),
					Component.literal("Reserved item never entered the other player's inventory"));
		} finally {
			RandomPickup.leave(owner);
		}
		test.assertFalse(item.hasPickUpDelay(), Component.literal("Releasing a claim restores the normal pickup delay"));
		item.playerTouch(other);
		test.assertTrue(other.getInventory().contains(new ItemStack(Items.DIAMOND)),
				Component.literal("Vanilla pickup resumes after a disconnect"));
		test.assertTrue(item.isRemoved(), Component.literal("Vanilla pickup consumes the released entity"));

		test.succeed();
	}

	@GameTest
	public void staleEntitySaveReplaysOnlyTheCommittedDebit(GameTestHelper test) {
		var player = test.makeMockServerPlayerInLevel();
		var source = test.spawnItem(Items.DIAMOND, new BlockPos(1, 2, 1));
		var stack = new ItemStack(Items.DIAMOND, 5);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal("Recovery test"));
		source.setItem(stack);
		CompoundTag before = source.saveWithoutId(new CompoundTag());
		test.assertValueEqual(PickupRecovery.deliver(player, source, 2).orElseThrow(), 2,
				Component.literal("The transfer is committed with the player inventory"));
		RandomPickup.consume(source, 2);

		ItemEntity restored = new ItemEntity(test.getLevel(), 0, 0, 0, stack.copy());
		restored.load(before);
		test.assertFalse(PickupRecovery.blocked(restored), Component.literal("The three remaining items are available"));
		test.assertTrue(ItemStack.matches(restored.getItem(), stack.copyWithCount(3)),
				Component.literal("The old save is debited once and retains its components"));
		test.assertFalse(PickupRecovery.blocked(restored), Component.literal("Repeated inspection is safe"));

		ItemEntity savedAgain = new ItemEntity(test.getLevel(), 0, 0, 0, stack.copy());
		savedAgain.load(restored.saveWithoutId(new CompoundTag()));
		test.assertFalse(PickupRecovery.blocked(savedAgain), Component.literal("A saved stamp prevents a second debit"));
		test.assertTrue(ItemStack.matches(savedAgain.getItem(), stack.copyWithCount(3)),
				Component.literal("A second load still has three items"));
		test.succeed();
	}

	@GameTest
	public void sampleAudioProducesAnOfflineTranscript(GameTestHelper test) throws Exception {
		String fixture = System.getenv("SAYIT_SPEECH_FIXTURE");
		if (fixture == null) {
			test.succeed();
			return;
		}
		test.assertTrue(FabricLoader.getInstance().isModLoaded("voicechat"),
				Component.literal("Simple Voice Chat is installed for the speech test"));
		Path files = Path.of(fixture);
		var model = PickupSpeech.find(files, Languages.of("en"));
		test.assertTrue(model != null, Component.literal("The English Vosk archive is installed"));
		int best = 0;
		try (var audio = AudioSystem.getAudioInputStream(files.resolve("test.wav").toFile());
				var recognition = model.open()) {
			var pcm = ByteBuffer.wrap(audio.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
			while (pcm.hasRemaining()) {
				short[] frame = new short[Math.min(320, pcm.remaining())];
				pcm.get(frame);
				best = Math.max(best, Scorer.score(recognition.accept(frame, true), "one zero", true));
			}
		}
		test.assertTrue(best >= 85, Component.literal("Vosk recognized the spoken numbers (score " + best + ")"));
		test.succeed();
	}
}
