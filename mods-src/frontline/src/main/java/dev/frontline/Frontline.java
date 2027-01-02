package dev.frontline;

import dev.frontline.airstrike.AirborneDropManager;
import dev.frontline.airstrike.AirstrikeManager;
import dev.frontline.airstrike.GradBarrageManager;
import dev.frontline.airstrike.SuperbWarfareCompatibility;
import dev.frontline.audit.AuditEvents;
import dev.frontline.blocks.ModBlocks;
import dev.frontline.client.ClientBootstrap;
import dev.frontline.contracts.ContractManager;
import dev.frontline.economy.MarketEconomy;
import dev.frontline.events.EventManager;
import dev.frontline.field.FieldOpsManager;
import dev.frontline.factions.FactionCommands;
import dev.frontline.factions.FactionConfig;
import dev.frontline.factions.FactionProtection;
import dev.frontline.garrison.GarrisonManager;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.items.CreditItems;
import dev.frontline.items.ModCreativeTab;
import dev.frontline.items.ModItems;
import dev.frontline.loot.LootManager;
import dev.frontline.net.ModNetwork;
import dev.frontline.radio.RadioTowerData;
import dev.frontline.regen.RegenerationManager;
import dev.frontline.squads.CombinedArmsManager;
import dev.frontline.squads.EasyNpcSpawner;
import dev.frontline.squads.SquadCommandManager;
import dev.frontline.tech.TechManager;
import dev.frontline.terminal.TerminalManager;
import dev.frontline.zones.ControlPointManager;
import dev.frontline.zones.UnitMarkerSync;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(Frontline.ID)
public final class Frontline {
    public static final String ID = "frontline";

    public Frontline(FMLJavaModLoadingContext context) {
        var modBus = context.getModEventBus();
        CreditItems.ITEMS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModBlocks.BLOCKS.register(modBus);
        ModBlocks.ITEMS.register(modBus);
        ModBlocks.BLOCK_ENTITIES.register(modBus);
        ModCreativeTab.TABS.register(modBus);
        ModNetwork.init();

        FactionConfig.load();

        var audit = new AuditEvents();
        var forgeBus = MinecraftForge.EVENT_BUS;

        forgeBus.addListener(SuperbWarfareCompatibility::starting);
        forgeBus.addListener(AirstrikeManager::tick);
        forgeBus.addListener(AirstrikeManager::stopping);
        forgeBus.addListener(GradBarrageManager::tick);
        forgeBus.addListener(GradBarrageManager::stopping);
        forgeBus.addListener(AirborneDropManager::tick);
        forgeBus.addListener(AirborneDropManager::stopping);
        forgeBus.addListener(SquadCommandManager::onMount);
        forgeBus.addListener(CombinedArmsManager::started);
        forgeBus.addListener(CombinedArmsManager::stopping);
        forgeBus.addListener(CombinedArmsManager::register);
        forgeBus.addListener(CombinedArmsManager::loaded);
        forgeBus.addListener(CombinedArmsManager::removed);
        forgeBus.addListener(CombinedArmsManager::tick);
        forgeBus.addListener(EventPriority.HIGHEST, CombinedArmsManager::mount);
        forgeBus.addListener(EventPriority.HIGH, CombinedArmsManager::attack);
        forgeBus.addListener(RegenerationManager::started);
        forgeBus.addListener(RegenerationManager::tick);
        forgeBus.addListener(RegenerationManager::register);
        forgeBus.addListener(LootManager::started);
        forgeBus.addListener(LootManager::stopping);
        forgeBus.addListener(LootManager::register);
        forgeBus.addListener(EventPriority.LOWEST, LootManager::placed);
        forgeBus.addListener(EventPriority.LOWEST, LootManager::broken);
        forgeBus.addListener(EventPriority.LOWEST, LootManager::clicked);
        forgeBus.addListener(LootManager::opened);
        forgeBus.addListener(LootManager::closed);
        forgeBus.addListener(LootManager::tick);
        forgeBus.addListener(EventManager::started);
        forgeBus.addListener(EventManager::stopping);
        forgeBus.addListener(EventManager::register);
        forgeBus.addListener(EventManager::tick);
        forgeBus.addListener(EventPriority.LOWEST, EventManager::death);
        forgeBus.addListener(EventPriority.HIGH, EventManager::mount);
        forgeBus.addListener(EventManager::loaded);
        forgeBus.addListener(EventManager::broken);
        forgeBus.addListener(TechManager::register);
        forgeBus.addListener(HqBuildingsManager::register);
        forgeBus.addListener(HqBuildingsManager::onGuardJoin);
        forgeBus.addListener(HqBuildingsManager::onGuardLeave);
        forgeBus.addListener(FieldOpsManager::register);

        forgeBus.addListener(FactionCommands::register);
        forgeBus.addListener(EventPriority.HIGH, FactionProtection::onExplosionDetonate);
        forgeBus.addListener(EventPriority.HIGH, FactionProtection::onBreak);
        forgeBus.addListener(EventPriority.HIGH, FactionProtection::onPlace);
        forgeBus.addListener(EventPriority.HIGH, FactionProtection::onAttack);
        forgeBus.addListener(EventPriority.HIGH, FactionProtection::onChangeTarget);

        forgeBus.addListener(RadioTowerData::register);
        forgeBus.addListener(RadioTowerData::start);
        forgeBus.addListener(RadioTowerData::tick);

        forgeBus.addListener(ControlPointManager::register);
        forgeBus.addListener(ControlPointManager::started);
        forgeBus.addListener(ControlPointManager::loggedIn);
        forgeBus.addListener(ControlPointManager::tick);
        forgeBus.addListener(UnitMarkerSync::tick);

        forgeBus.addListener(EasyNpcSpawner::register);
        forgeBus.addListener(SquadCommandManager::started);
        forgeBus.addListener(SquadCommandManager::loggedIn);
        forgeBus.addListener(SquadCommandManager::tick);
        forgeBus.addListener(TerminalManager::register);

        forgeBus.addListener(GarrisonManager::started);
        forgeBus.addListener(GarrisonManager::tick);
        forgeBus.addListener(GarrisonManager::register);
        forgeBus.addListener(EventPriority.LOWEST, GarrisonManager::onDeath);

        forgeBus.addListener(MarketEconomy::started);
        forgeBus.addListener(MarketEconomy::tick);
        forgeBus.addListener(MarketEconomy::register);

        forgeBus.addListener(ContractManager::started);
        forgeBus.addListener(ContractManager::register);
        forgeBus.addListener(EventPriority.LOWEST, ContractManager::onModulePlaced);

        forgeBus.addListener(audit::registerCommands);
        forgeBus.addListener(audit::serverStarted);
        forgeBus.addListener(audit::serverStopping);
        forgeBus.addListener(audit::command);
        forgeBus.addListener(EventPriority.LOWEST, audit::gameModeChanged);

        DistExecutor.safeRunWhenOn(Dist.CLIENT, () -> ClientBootstrap::init);
    }
}
