package com.spicesfire.sayitenglish.mixin;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import com.spicesfire.sayitenglish.RandomPickup;
import com.spicesfire.sayitenglish.PickupRecovery;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemEntity.class)
abstract class PickupItemMixin implements PickupRecovery.Source {
	@Unique
	private int sayItDebit;
	@Unique
	private boolean sayItInspected;

	@Override
	public int sayItDebit() { return sayItDebit; }

	@Override
	public void sayItDebit(int amount) { sayItDebit = amount; }

	@Override
	public boolean sayItInspected() { return sayItInspected; }

	@Override
	public void sayItInspected(boolean inspected) { sayItInspected = inspected; }

	@Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
	private void sayItSaveDebit(CompoundTag data, CallbackInfo ci) {
		if (sayItDebit != 0) {
			data.putInt(PickupRecovery.DEBIT, sayItDebit);
		}
	}

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void sayItReadDebit(CompoundTag data, CallbackInfo ci) {
		sayItDebit = data.getIntOr(PickupRecovery.DEBIT, 0);
		sayItInspected = false;
	}

	@Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
	private void sayItBlockClaimedPickup(Player player, CallbackInfo ci) {
		if (RandomPickup.held((ItemEntity) (Object) this)) {
			ci.cancel();
		}
	}

	@Inject(method = "playerTouch", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/player/Inventory;add(Lnet/minecraft/world/item/ItemStack;)Z"), cancellable = true)
	private void sayItOfferPickup(Player player, CallbackInfo ci) {
		if (player instanceof ServerPlayer serverPlayer && RandomPickup.reserve((ItemEntity) (Object) this, serverPlayer)) {
			ci.cancel();
		}
	}

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void sayItPauseClaimedItem(CallbackInfo ci) {
		if (RandomPickup.held((ItemEntity) (Object) this)) {
			ci.cancel();
		}
	}

	@Inject(method = "isMergable", at = @At("HEAD"), cancellable = true)
	private void sayItBlockMerge(CallbackInfoReturnable<Boolean> cir) {
		// Keep any remainder attached to the entity UUID used by the durable debit.
		if (sayItDebit != 0 || RandomPickup.held((ItemEntity) (Object) this)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "hasPickUpDelay", at = @At("HEAD"), cancellable = true)
	private void sayItDeferMobPickup(CallbackInfoReturnable<Boolean> cir) {
		if (RandomPickup.held((ItemEntity) (Object) this)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
	private void sayItProtectClaim(CallbackInfoReturnable<Boolean> cir) {
		if (RandomPickup.held((ItemEntity) (Object) this)) {
			cir.setReturnValue(false);
		}
	}
}
*///?}
