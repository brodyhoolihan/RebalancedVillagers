package dev.villagertrades.mixin;

import dev.villagertrades.TradeEngine;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.item.trading.TradeSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wraps the moment a villager rolls trades from a trade set (new villager, new job, level-up).
 * HEAD tells the engine which profession/level is being rolled; RETURN appends "add" rules and clears the context.
 */
@Mixin(AbstractVillager.class)
public abstract class AbstractVillagerMixin {

    @Inject(method = "addOffersFromTradeSet", at = @At("HEAD"))
    private void villagertrades$begin(ServerLevel level, MerchantOffers offers, ResourceKey<TradeSet> tradeSet, CallbackInfo ci) {
        TradeEngine.begin((Entity) (Object) this, tradeSet);
    }

    @Inject(method = "addOffersFromTradeSet", at = @At("RETURN"))
    private void villagertrades$end(ServerLevel level, MerchantOffers offers, ResourceKey<TradeSet> tradeSet, CallbackInfo ci) {
        TradeEngine.finish((Entity) (Object) this, offers);
    }
}
