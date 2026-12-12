package com.spicesfire.sayitenglish.mixin;

//? if fabric && >=1.21.5 && <1.21.6 {
/*import com.spicesfire.sayitenglish.RandomPickup;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HopperBlockEntity.class)
abstract class PickupHopperMixin {
	@Inject(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z",
			at = @At("HEAD"), cancellable = true)
	private static void sayItExcludeClaim(Container container, ItemEntity entity, CallbackInfoReturnable<Boolean> cir) {
		if (RandomPickup.held(entity)) {
			cir.setReturnValue(false);
		}
	}
}
*///?}
