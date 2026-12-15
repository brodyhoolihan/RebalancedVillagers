package dev.villagertrades;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.item.trading.VillagerTrade;

import java.util.Optional;

public final class TradeCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("villagertrades")
                .requires(PermissionPredicates.require(
                        Identifier.fromNamespaceAndPath(VillagerTradesMod.MOD_ID, "admin"), PermissionLevel.GAMEMASTERS))
                .then(Commands.literal("reload").executes(ctx -> reload(ctx.getSource())))
                .then(Commands.literal("trades")
                        .then(Commands.argument("profession", IdentifierArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(
                                        BuiltInRegistries.VILLAGER_PROFESSION.keySet(), b))
                                .then(Commands.argument("level", IntegerArgumentType.integer(1, 5))
                                        .executes(ctx -> list(
                                                ctx.getSource(),
                                                IdentifierArgument.getId(ctx, "profession"),
                                                IntegerArgumentType.getInteger(ctx, "level")))))));
    }

    private static int reload(CommandSourceStack src) {
        TradeEngine.Result r = TradeEngine.reload();
        if (!r.ok()) {
            src.sendFailure(Component.literal("Could not read villagertrades.json (see server log). Previous settings are still active."));
            return 0;
        }
        src.sendSuccess(() -> Component.literal("Villager Trades reloaded: " + r.tradeRules() + " trade rule(s) active, "
                + r.disabled() + " disabled, " + r.rejected() + " rejected; cure settings "
                + (r.cureActive() ? "ACTIVE" : "off (vanilla)") + ". Only newly rolled trades are affected."), true);
        return r.tradeRules();
    }

    /** Lists the vanilla trade ids a profession can roll at a level; open data/<ns>/villager_trade/<id>.json for the items. */
    private static int list(CommandSourceStack src, Identifier profession, int level) {
        Identifier setId = Identifier.fromNamespaceAndPath(profession.getNamespace(), profession.getPath() + "/level_" + level);
        ResourceKey<TradeSet> key = ResourceKey.create(Registries.TRADE_SET, setId);
        Optional<Holder.Reference<TradeSet>> set = src.registryAccess().lookupOrThrow(Registries.TRADE_SET).get(key);
        if (set.isEmpty()) {
            src.sendFailure(Component.literal("No trade set " + setId));
            return 0;
        }
        src.sendSuccess(() -> Component.literal("Trades " + setId + " can roll:"), false);
        int n = 0;
        for (Holder<VillagerTrade> trade : set.get().value().trades()) {
            String id = trade.unwrapKey().map(k -> k.identifier().toString()).orElse("(inline trade)");
            src.sendSuccess(() -> Component.literal(" - " + id), false);
            n++;
        }
        return n;
    }

    private TradeCommand() {}
}
