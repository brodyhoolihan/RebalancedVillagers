package dev.villagertrades.mixin;

import dev.villagertrades.CureTracker;
import dev.villagertrades.TradeEngine;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Villager.class)
public abstract class VillagerMixin {

    /** Optionally swallow vanilla's cure gossip (major +20 / minor +25) so our configurable discount fully replaces it. */
    @Inject(method = "onReputationEventFrom", at = @At("HEAD"), cancellable = true)
    private void villagertrades$suppressVanillaCure(ReputationEventType type, Entity source, CallbackInfo ci) {
        if (type == ReputationEventType.ZOMBIE_VILLAGER_CURED && CureTracker.suppressVanillaCure()) {
            ci.cancel();
        }
    }

    /** Vanilla has just applied reputation/Hero discounts to this villager's offers for this player; add ours on top. */
    @Inject(method = "updateSpecialPrices", at = @At("RETURN"))
    private void villagertrades$applyCureDiscount(Player player, CallbackInfo ci) {
        Villager self = (Villager) (Object) this;
        CureTracker.applyDiscount(self, player);
        TradeEngine.capTotalDiscounts(self.getOffers());
    }
}
