package dev.villagertrades;

import dev.villagertrades.config.ModConfig;
import dev.villagertrades.config.ModConfig.CureSettings;
import dev.villagertrades.config.ModConfig.Rule;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.item.trading.TradeSet;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static dev.villagertrades.VillagerTradesMod.LOGGER;

/**
 * Since 26.1 villager trades are data (villager_trade / trade_set registries), so there is no trade table to patch.
 * Instead we hook the moment a villager rolls a trade set:
 *   - AbstractVillagerMixin tells us which profession/level is being rolled (from the trade set id, e.g. minecraft:fletcher/level_1)
 *   - VillagerTradeMixin hands us each finished MerchantOffer to remove (return null) or edit
 *   - after the roll, "add" rules append their offers
 */
public final class TradeEngine {
    private static final Pattern TRADE_SET_PATH = Pattern.compile("^(.+)/level_(\\d+)$");

    public record Result(boolean ok, int tradeRules, int disabled, int rejected, boolean cureActive) {}

    private record Active(CureSettings cure, List<Rule> rules) {}

    private record Context(Identifier profession, int level, Entity trader) {}

    private static volatile Active active = new Active(new CureSettings(), List.of());
    private static final ThreadLocal<Context> CONTEXT = new ThreadLocal<>();

    public static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("villagertrades.json");
    }

    public static CureSettings cure() {
        return active.cure();
    }

    public static synchronized Result reload() {
        ModConfig cfg = ModConfig.loadOrCreate(configPath());
        if (cfg == null) return new Result(false, 0, 0, 0, false);

        int disabled = 0, rejected = 0;
        List<Rule> valid = new ArrayList<>();
        for (int i = 0; i < cfg.rules.size(); i++) {
            Rule r = cfg.rules.get(i);
            if (!r.enabled) { disabled++; continue; }
            String err = r.validate();
            if (err != null) {
                LOGGER.error("Rule {} rejected: {}", r.describe(i), err);
                rejected++;
                continue;
            }
            valid.add(r);
        }

        CureSettings cure = cfg.cure;
        String cureErr = cure.validate();
        if (cureErr != null) {
            LOGGER.error("Cure settings rejected, curing stays vanilla: {}", cureErr);
            cure = new CureSettings();
        }

        active = new Active(cure, List.copyOf(valid));
        return new Result(true, valid.size(), disabled, rejected, cure.enabled);
    }

    // ------------------------------------------------------------------ called from mixins

    public static void begin(Entity trader, ResourceKey<TradeSet> tradeSet) {
        CONTEXT.remove();
        try {
            Identifier id = tradeSet.identifier();
            Matcher m = TRADE_SET_PATH.matcher(id.getPath());
            if (!m.matches()) return; // wandering trader etc.
            Identifier profession = Identifier.fromNamespaceAndPath(id.getNamespace(), m.group(1));
            if (!BuiltInRegistries.VILLAGER_PROFESSION.containsKey(profession)) return;
            CONTEXT.set(new Context(profession, Integer.parseInt(m.group(2)), trader));
        } catch (RuntimeException e) {
            LOGGER.error("Could not read trade set context", e);
        }
    }

    /** Remove/edit rules. Returns the same instance if untouched, a new offer if edited, or null if removed. */
    public static MerchantOffer transform(MerchantOffer offer) {
        Context ctx = CONTEXT.get();
        if (ctx == null) return offer;
        MerchantOffer current = offer;
        for (Rule r : active.rules()) {
            Rule.Kind kind = r.kind();
            if (kind == Rule.Kind.ADD || kind == Rule.Kind.DISCOUNT) continue;
            if (!r.appliesTo(ctx.profession(), ctx.level()) || !r.matches(current)) continue;
            if (kind == Rule.Kind.REMOVE) return null;
            try {
                current = r.applyEdit(current, ctx.trader());
            } catch (RuntimeException e) {
                LOGGER.error("Edit rule failed, keeping trade unchanged: {}", e.getMessage());
            }
        }
        return current;
    }

    /** Add rules, then clear the context. */
    public static void finish(Entity trader, MerchantOffers offers) {
        Context ctx = CONTEXT.get();
        CONTEXT.remove();
        if (ctx == null) return;
        for (Rule r : active.rules()) {
            if (r.kind() != Rule.Kind.ADD || !r.appliesTo(ctx.profession(), ctx.level())) continue;
            if (r.chance < 1.0 && ThreadLocalRandom.current().nextDouble() >= r.chance) continue;
            try {
                offers.add(r.buildOffer(trader));
            } catch (RuntimeException e) {
                LOGGER.error("Added trade failed to build, skipping: {}", e.getMessage());
            }
        }
    }

    // ------------------------------------------------------------------ discount caps

    /** Strictest maxDiscount of all matching discount rules of the given scope, or -1 if none match. */
    private static int discountCap(MerchantOffer offer, boolean totalScope) {
        int cap = -1;
        for (Rule r : active.rules()) {
            if (r.kind() != Rule.Kind.DISCOUNT || r.scopeAll() != totalScope || !r.matches(offer)) continue;
            cap = cap < 0 ? r.maxDiscount : Math.min(cap, r.maxDiscount);
        }
        return cap;
    }

    /** Limits this mod's cure discount for one offer ("cure" scope rules). Returns the discount to actually apply. */
    public static int capCureDiscount(MerchantOffer offer, int discount) {
        int cap = discountCap(offer, false);
        return cap >= 0 ? Math.min(discount, cap) : discount;
    }

    /** Limits the total discount of each offer ("all" scope rules), after every discount has been applied. */
    public static void capTotalDiscounts(Iterable<MerchantOffer> offers) {
        for (MerchantOffer offer : offers) {
            int diff = offer.getSpecialPriceDiff();
            if (diff >= 0) continue; // only discounts, never surcharges
            int cap = discountCap(offer, true);
            if (cap >= 0 && -diff > cap) offer.setSpecialPriceDiff(-cap);
        }
    }

    private TradeEngine() {}
}
