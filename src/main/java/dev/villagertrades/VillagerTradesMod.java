package dev.villagertrades;

import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VillagerTradesMod implements DedicatedServerModInitializer {
    public static final String MOD_ID = "villagertrades";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitializeServer() {
        CureTracker.init();
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            TradeEngine.Result r = TradeEngine.reload();
            if (r.ok()) {
                LOGGER.info("{} trade rule(s) active ({} disabled, {} rejected); cure settings {}.",
                        r.tradeRules(), r.disabled(), r.rejected(), r.cureActive() ? "ACTIVE" : "vanilla");
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) ->
                TradeCommand.register(dispatcher));
    }
}
