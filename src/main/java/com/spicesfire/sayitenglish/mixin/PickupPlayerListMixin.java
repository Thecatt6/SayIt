package com.spicesfire.sayitenglish.mixin;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import java.util.Optional;

import com.spicesfire.sayitenglish.PickupRecovery;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.PlayerDataStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerList.class)
abstract class PickupPlayerListMixin {
	@Shadow @Final private PlayerDataStorage playerIo;

	@Inject(method = "load", at = @At("HEAD"), cancellable = true)
	private void sayItLoadDurableHostInventory(ServerPlayer player, CallbackInfoReturnable<Optional<CompoundTag>> cir) {
		if (PickupRecovery.preferPlayerFile(player)) {
			Optional<CompoundTag> playerData = playerIo.load(player);
			if (playerData.isPresent()) {
				cir.setReturnValue(playerData);
			}
		}
	}
}
*///?}
