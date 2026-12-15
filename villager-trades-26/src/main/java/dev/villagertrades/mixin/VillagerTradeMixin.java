package dev.villagertrades.mixin;

import dev.villagertrades.TradeEngine;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.VillagerTrade;
import net.minecraft.world.level.storage.loot.LootContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every data-driven trade turns into a MerchantOffer here. We let vanilla build it, then remove/edit it.
 * Returning null makes vanilla treat the trade as "not available" and roll another one from the pool.
 */
@Mixin(VillagerTrade.class)
public abstract class VillagerTradeMixin {

    @Inject(method = "getOffer", at = @At("RETURN"), cancellable = true)
    private void villagertrades$transform(LootContext context, CallbackInfoReturnable<MerchantOffer> cir) {
        MerchantOffer original = cir.getReturnValue();
        if (original == null) return;
        MerchantOffer result = TradeEngine.transform(original);
        if (result != original) cir.setReturnValue(result);
    }
}
