package com.spicesfire.sayitenglish.mixin;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import com.spicesfire.sayitenglish.PickupRecovery;
import com.spicesfire.sayitenglish.RandomPickup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class PickupPlayerMixin implements PickupRecovery.Recipient {
	@Unique
	private String sayItLastReceipt = "";

	@Override
	public String sayItReceipt() {
		return sayItLastReceipt;
	}

	@Override
	public void sayItReceipt(String receipt) {
		sayItLastReceipt = receipt;
	}

	@Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
	private void sayItSaveReceipt(CompoundTag data, CallbackInfo ci) {
		if (!sayItLastReceipt.isEmpty()) {
			data.putString(PickupRecovery.RECEIPT, sayItLastReceipt);
		}
	}

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void sayItReadReceipt(CompoundTag data, CallbackInfo ci) {
		sayItLastReceipt = data.getStringOr(PickupRecovery.RECEIPT, "");
	}

	@Inject(method = "restoreFrom", at = @At("TAIL"))
	private void sayItKeepReceiptOnRespawn(ServerPlayer previous, boolean keepEverything, CallbackInfo ci) {
		sayItLastReceipt = ((PickupRecovery.Recipient) previous).sayItReceipt();
	}

	@Inject(method = "die", at = @At("HEAD"))
	private void sayItReleasePickupsOnDeath(DamageSource source, CallbackInfo ci) {
		RandomPickup.playerDied((ServerPlayer) (Object) this);
	}
}
*///?}
