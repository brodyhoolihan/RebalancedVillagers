package dev.villagertrades.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.villagertrades.VillagerTradesMod;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Plain-data model of config/villagertrades.json, plus the matching/editing logic of each trade rule. */
public final class ModConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final String ANY = "*";

    public CureSettings cure = new CureSettings();
    public List<Rule> rules = new ArrayList<>();

    private static final String DEFAULT_FILE = """
            {
              "_help": "See README.md. Everything here is OFF by default: vanilla trades and vanilla curing are untouched until you change this file. Run /villagertrades reload after editing.",
              "cure": {
                "enabled": false,
                "maxCures": 1,
                "emeraldDiscountPerCure": 5,
                "replaceVanillaDiscount": true
              },
              "rules": []
            }
            """;

    /** Returns null if the file could not be parsed (caller keeps whatever was active before). */
    public static ModConfig loadOrCreate(Path path) {
        try {
            if (!Files.exists(path)) {
                Files.createDirectories(path.getParent());
                Files.writeString(path, DEFAULT_FILE, StandardCharsets.UTF_8);
            }
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                ModConfig cfg = GSON.fromJson(reader, ModConfig.class);
                if (cfg == null) cfg = new ModConfig();
                if (cfg.cure == null) cfg.cure = new CureSettings();
                if (cfg.rules == null) cfg.rules = new ArrayList<>();
                cfg.rules.removeIf(r -> r == null);
                return cfg;
            }
        } catch (IOException | JsonParseException e) {
            VillagerTradesMod.LOGGER.error("Could not read {}: {}", path, e.getMessage());
            return null;
        }
    }

    // ------------------------------------------------------------------ cure

    public static class CureSettings {
        /** false = completely vanilla curing. */
        public boolean enabled = false;
        /** How many cures of the same villager by the same player count. 1 = like vanilla. -1 = unlimited. */
        public int maxCures = 1;
        /** Every counted cure lowers the price of every trade of that villager by this many items (first cost slot). */
        public int emeraldDiscountPerCure = 5;
        /** true = vanilla's own cure reputation is switched off, so only the numbers above apply. */
        public boolean replaceVanillaDiscount = true;

        public String validate() {
            if (maxCures < -1) return "cure.maxCures must be -1 (unlimited) or >= 0";
            if (emeraldDiscountPerCure < 0) return "cure.emeraldDiscountPerCure must be >= 0";
            return null;
        }
    }

    // ------------------------------------------------------------------ Rule

    public static class Rule {
        public String comment;
        public boolean enabled = true;
        /** remove | edit | add */
        public String action;
        /** e.g. "minecraft:fletcher", or "*" for every villager profession (remove/edit only). */
        public String profession;
        /** 1-5, or 0 for all levels (remove/edit only; add needs a level). */
        public int level = 0;
        /** remove/edit: which existing trades to hit. Omit to hit every trade in scope. */
        public Match match;
        /** edit: fields to overwrite on matched trades. Omitted fields are kept. */
        public TradeSpec set;
        /** add: the new trade. */
        public TradeSpec trade;
        /** add: probability (0.0-1.0) that a villager gets this trade when it rolls that level. 1.0 = always. */
        public double chance = 1.0;
        /** discount: the most the matched trades can be discounted, in items off the first cost slot. 0 = never discounted. */
        public Integer maxDiscount;
        /** discount: "cure" = caps only this mod's cure discount (default); "all" = caps the total discount (cure, trading reputation, Hero of the Village). */
        public String scope = "cure";

        public boolean scopeAll() {
            return "all".equalsIgnoreCase(scope);
        }

        public enum Kind { REMOVE, EDIT, ADD, DISCOUNT }

        public Kind kind() {
            if (action == null) return null;
            return switch (action.toLowerCase(Locale.ROOT)) {
                case "remove" -> Kind.REMOVE;
                case "edit" -> Kind.EDIT;
                case "add" -> Kind.ADD;
                case "discount" -> Kind.DISCOUNT;
                default -> null;
            };
        }

        public String describe(int index) {
            return "#" + (index + 1) + (comment != null ? " (" + comment + ")" : "");
        }

        /** Returns an error message, or null when the rule is usable. */
        public String validate() {
            Kind k = kind();
            if (k == null) return "'action' must be remove, edit or add";
            if (profession == null) return "missing 'profession'";
            if (!ANY.equals(profession)) {
                Identifier id = Identifier.tryParse(profession);
                if (id == null || !BuiltInRegistries.VILLAGER_PROFESSION.containsKey(id)) {
                    return "unknown profession '" + profession + "'";
                }
            }
            if (level < 0 || level > 5) return "'level' must be 0-5";
            String err;
            switch (k) {
                case REMOVE:
                    return match == null ? null : match.validate();
                case EDIT:
                    if (set == null) return "edit rules need a 'set' block";
                    err = set.validate();
                    if (err != null) return err;
                    return match == null ? null : match.validate();
                case DISCOUNT:
                    if (maxDiscount == null || maxDiscount < 0) return "discount rules need 'maxDiscount' (0 or more)";
                    if (!"cure".equalsIgnoreCase(scope) && !"all".equalsIgnoreCase(scope)) return "'scope' must be cure or all";
                    return match == null ? null : match.validate();
                case ADD:
                    if (level == 0) return "add rules need a specific level (1-5)";
                    if (ANY.equals(profession)) return "add rules need a specific profession";
                    if (chance < 0.0 || chance > 1.0) return "'chance' must be between 0.0 and 1.0";
                    if (trade == null || trade.costA == null || trade.result == null) {
                        return "add rules need 'trade' with at least costA and result";
                    }
                    return trade.validate();
            }
            return null;
        }

        public boolean appliesTo(Identifier professionId, int lvl) {
            if (level != 0 && level != lvl) return false;
            return ANY.equals(profession) || professionId.equals(Identifier.tryParse(profession));
        }

        public boolean matches(MerchantOffer offer) {
            return match == null || match.test(offer);
        }

        /** Builds a modified copy of {@code o} using this rule's 'set' block. */
        public MerchantOffer applyEdit(MerchantOffer o, Entity trader) {
            RegistryAccess access = trader.level().registryAccess();
            ItemCost a = set.costA != null ? set.costA.toCost() : o.getItemCostA();
            Optional<ItemCost> b;
            if (set.clearCostB) b = Optional.empty();
            else if (set.costB != null) b = Optional.of(set.costB.toCost());
            else b = o.getItemCostB();
            ItemStack result = set.result != null ? set.result.toStack(access) : o.getResult().copy();
            int maxUses = set.maxUses != null ? set.maxUses : o.getMaxUses();
            int xp = set.xp != null ? set.xp : o.getXp();
            float mult = set.priceMultiplier != null ? set.priceMultiplier : o.getPriceMultiplier();
            return new MerchantOffer(a, b, result, o.getUses(), maxUses, xp, mult, o.getDemand());
        }

        /** Builds a brand new offer from this rule's 'trade' block. */
        public MerchantOffer buildOffer(Entity trader) {
            RegistryAccess access = trader.level().registryAccess();
            Optional<ItemCost> b = trade.costB != null ? Optional.of(trade.costB.toCost()) : Optional.empty();
            return new MerchantOffer(
                    trade.costA.toCost(),
                    b,
                    trade.result.toStack(access),
                    trade.maxUses != null ? trade.maxUses : 12,
                    trade.xp != null ? trade.xp : 5,
                    trade.priceMultiplier != null ? trade.priceMultiplier : 0.05f);
        }
    }

    // ------------------------------------------------------------------ Match

    public static class Match {
        public String result;
        public String costA;
        public String costB;
        public Integer resultCount;
        public Integer costACount;
        public Integer costBCount;
        /** Matches if the result item (or enchanted book) carries this enchantment. */
        public String enchantment;

        String validate() {
            for (String s : new String[]{result, costA, costB, enchantment}) {
                if (s != null && Identifier.tryParse(s) == null) return "invalid id '" + s + "' in 'match'";
            }
            return null;
        }

        boolean test(MerchantOffer o) {
            ItemStack res = o.getResult();
            ItemStack a = o.getItemCostA().itemStack();
            ItemStack b = o.getItemCostB().map(ItemCost::itemStack).orElse(ItemStack.EMPTY);
            if (result != null && !sameItem(result, res)) return false;
            if (costA != null && !sameItem(costA, a)) return false;
            if (costB != null && !sameItem(costB, b)) return false;
            if (resultCount != null && res.getCount() != resultCount) return false;
            if (costACount != null && a.getCount() != costACount) return false;
            if (costBCount != null && b.getCount() != costBCount) return false;
            if (enchantment != null && !hasEnchantment(res, enchantment)) return false;
            return true;
        }

        private static boolean sameItem(String configured, ItemStack stack) {
            Identifier want = Identifier.tryParse(configured);
            return want != null && want.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        }

        private static boolean hasEnchantment(ItemStack stack, String id) {
            Identifier want = Identifier.tryParse(id);
            if (want == null) return false;
            for (var component : List.of(DataComponents.STORED_ENCHANTMENTS, DataComponents.ENCHANTMENTS)) {
                ItemEnchantments ench = stack.getOrDefault(component, ItemEnchantments.EMPTY);
                for (Holder<Enchantment> h : ench.keySet()) {
                    if (h.is(want)) return true;
                }
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ TradeSpec / ItemSpec

    public static class TradeSpec {
        public ItemSpec costA;
        public ItemSpec costB;
        /** edit only: remove the second cost slot. */
        public boolean clearCostB = false;
        public ItemSpec result;
        public Integer maxUses;
        public Integer xp;
        public Float priceMultiplier;

        String validate() {
            for (ItemSpec s : new ItemSpec[]{costA, costB, result}) {
                if (s != null) {
                    String e = s.validate();
                    if (e != null) return e;
                }
            }
            if (maxUses != null && maxUses < 1) return "'maxUses' must be >= 1";
            if (xp != null && xp < 0) return "'xp' must be >= 0";
            if (priceMultiplier != null && priceMultiplier < 0) return "'priceMultiplier' must be >= 0";
            return null;
        }
    }

    public static class ItemSpec {
        public String item;
        public int count = 1;
        /** Result items only. {"minecraft:mending": 1}. Enchanted books store them as stored enchantments. */
        public Map<String, Integer> enchantments;

        String validate() {
            if (item == null) return "item spec is missing 'item'";
            Identifier id = Identifier.tryParse(item);
            if (id == null || BuiltInRegistries.ITEM.getOptional(id).isEmpty() || id.getPath().equals("air")) {
                return "unknown item '" + item + "'";
            }
            if (count < 1) return "'count' must be >= 1 for " + item;
            if (enchantments != null) {
                for (String e : enchantments.keySet()) {
                    if (Identifier.tryParse(e) == null) return "invalid enchantment id '" + e + "'";
                }
            }
            return null;
        }

        private Item resolve() {
            return BuiltInRegistries.ITEM.getOptional(Identifier.tryParse(item)).orElseThrow();
        }

        private int clampedCount(Item i) {
            return Math.max(1, Math.min(count, new ItemStack(i, 1).getMaxStackSize()));
        }

        public ItemCost toCost() {
            Item i = resolve();
            return new ItemCost(i, clampedCount(i));
        }

        public ItemStack toStack(RegistryAccess access) {
            Item i = resolve();
            ItemStack stack = new ItemStack(i, clampedCount(i));
            if (enchantments != null && !enchantments.isEmpty()) {
                HolderLookup.RegistryLookup<Enchantment> lookup = access.lookupOrThrow(Registries.ENCHANTMENT);
                ItemEnchantments.Mutable m = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
                for (Map.Entry<String, Integer> e : enchantments.entrySet()) {
                    Holder<Enchantment> h = lookup.getOrThrow(
                            ResourceKey.create(Registries.ENCHANTMENT, Identifier.tryParse(e.getKey())));
                    m.set(h, e.getValue());
                }
                stack.set(i == Items.ENCHANTED_BOOK ? DataComponents.STORED_ENCHANTMENTS : DataComponents.ENCHANTMENTS,
                        m.toImmutable());
            }
            return stack;
        }
    }
}
