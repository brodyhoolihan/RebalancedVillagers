package dev.villagertrades;

import com.mojang.serialization.Codec;
import dev.villagertrades.config.ModConfig.CureSettings;
import dev.villagertrades.mixin.ZombieVillagerAccessor;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Counts how many times each player has cured each villager (saved on the villager itself, and carried across
 * villager -> zombie villager -> villager), and applies a flat price reduction per counted cure.
 */
public final class CureTracker {
    /** player UUID (string) -> number of cures. */
    public static final AttachmentType<Map<String, Integer>> CURES = AttachmentRegistry.<Map<String, Integer>>create(
            Identifier.fromNamespaceAndPath(VillagerTradesMod.MOD_ID, "cures"),
            builder -> builder
                    .persistent(Codec.unboundedMap(Codec.STRING, Codec.INT))
                    .copyOnDeath()); // "death" copy is what Fabric uses for mob conversion

    private static final Identifier PHASE = Identifier.fromNamespaceAndPath(VillagerTradesMod.MOD_ID, "after_attachment_copy");

    public static void init() {
        // Fabric copies attachments to the converted mob in the default phase; we must run after that.
        ServerLivingEntityEvents.MOB_CONVERSION.addPhaseOrdering(Event.DEFAULT_PHASE, PHASE);
        ServerLivingEntityEvents.MOB_CONVERSION.register(PHASE, (previous, converted, params) -> {
            if (previous instanceof ZombieVillager zombie && converted instanceof Villager villager) {
                onCured(zombie, villager);
            }
        });
    }

    public static boolean suppressVanillaCure() {
        CureSettings c = TradeEngine.cure();
        return c.enabled && c.replaceVanillaDiscount;
    }

    private static void onCured(ZombieVillager zombie, Villager villager) {
        if (!TradeEngine.cure().enabled) return;
        UUID starter = ((ZombieVillagerAccessor) zombie).villagertrades$getConversionStarter();
        if (starter == null) return;
        Player player = zombie.level().getPlayerByUUID(starter); // vanilla also needs the curing player online
        if (player == null) return;

        Map<String, Integer> updated = new HashMap<>(villager.getAttachedOrElse(CURES, Map.<String, Integer>of()));
        updated.merge(starter.toString(), 1, Integer::sum);
        villager.setAttached(CURES, Map.copyOf(updated));
    }

    public static int countedCures(Villager villager, UUID player) {
        int cures = villager.getAttachedOrElse(CURES, Map.<String, Integer>of()).getOrDefault(player.toString(), 0);
        int max = TradeEngine.cure().maxCures;
        return max >= 0 ? Math.min(cures, max) : cures;
    }

    public static void applyDiscount(Villager villager, Player player) {
        CureSettings c = TradeEngine.cure();
        if (!c.enabled || c.emeraldDiscountPerCure <= 0) return;
        int cures = countedCures(villager, player.getUUID());
        if (cures <= 0) return;
        long discount = (long) cures * c.emeraldDiscountPerCure;
        int d = (int) Math.min(discount, 1_000_000L);
        for (MerchantOffer offer : villager.getOffers()) {
            int applied = TradeEngine.capCureDiscount(offer, d); // per-trade "discount" rules
            if (applied > 0) offer.addToSpecialPriceDiff(-applied); // vanilla keeps the final price at >= 1 item
        }
    }

    private CureTracker() {}
}
