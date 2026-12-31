package dev.frontline.items;

import dev.frontline.Frontline;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class CreditItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, Frontline.ID);

    public static final RegistryObject<Item> CREDIT_1 = ITEMS.register("credit_1", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> CREDIT_5 = ITEMS.register("credit_5", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> CREDIT_10 = ITEMS.register("credit_10", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> CREDIT_50 = ITEMS.register("credit_50", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> CREDIT_100 = ITEMS.register("credit_100", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> CREDIT_500 = ITEMS.register("credit_500", () -> new Item(new Item.Properties()));

    public static final int[] DENOMINATIONS = {500, 100, 50, 10, 5, 1};

    private CreditItems() {}

    public static RegistryObject<Item> forValue(int value) {
        return switch (value) {
            case 500 -> CREDIT_500;
            case 100 -> CREDIT_100;
            case 50 -> CREDIT_50;
            case 10 -> CREDIT_10;
            case 5 -> CREDIT_5;
            default -> CREDIT_1;
        };
    }

    public static int valueOf(Item item) {
        if (item == CREDIT_500.get()) return 500;
        if (item == CREDIT_100.get()) return 100;
        if (item == CREDIT_50.get()) return 50;
        if (item == CREDIT_10.get()) return 10;
        if (item == CREDIT_5.get()) return 5;
        if (item == CREDIT_1.get()) return 1;
        return 0;
    }
}
