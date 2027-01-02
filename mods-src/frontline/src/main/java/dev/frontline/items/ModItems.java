package dev.frontline.items;

import dev.frontline.Frontline;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, Frontline.ID);

    public static final RegistryObject<Item> TERMINAL = ITEMS.register("terminal",
            () -> new TerminalItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> COMMAND_TABLET = ITEMS.register("command_tablet",
            () -> new CommandTabletItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> AIRSTRIKE_BEACON = ITEMS.register("airstrike_beacon",
            () -> new AirstrikeBeaconItem(new Item.Properties().stacksTo(4)));

    public static final RegistryObject<Item> GRAD_BEACON = ITEMS.register("grad_beacon",
            () -> new GradBeaconItem(new Item.Properties().stacksTo(4)));

    public static final RegistryObject<Item> WALLET = ITEMS.register("wallet",
            () -> new WalletItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> FIELD_MANUAL = ITEMS.register("field_manual",
            () -> new FieldManualItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BLACK_BOX = ITEMS.register("black_box",
            () -> new Item(new Item.Properties().stacksTo(8)));

    private ModItems() {}
}
