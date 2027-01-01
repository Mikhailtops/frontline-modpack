package dev.frontline.blocks;

import dev.frontline.Frontline;
import dev.frontline.loot.SupplyCrateBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, Frontline.ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, Frontline.ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, Frontline.ID);

    public static final RegistryObject<Block> RADIO_TOWER = BLOCKS.register("radio_tower",
            () -> new RadioTowerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(6.0f, 12.0f).sound(SoundType.METAL).noOcclusion()));

    public static final RegistryObject<Item> RADIO_TOWER_ITEM = ITEMS.register("radio_tower",
            () -> new BlockItem(RADIO_TOWER.get(), new Item.Properties()));

    public static final RegistryObject<Block> SIREN_BOX = BLOCKS.register("siren_box",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(3.0f, 6.0f).sound(SoundType.METAL)));

    public static final RegistryObject<Item> SIREN_BOX_ITEM = ITEMS.register("siren_box",
            () -> new BlockItem(SIREN_BOX.get(), new Item.Properties()));

    public static final RegistryObject<Block> AIRDROP_CRATE = BLOCKS.register("airdrop_crate",
            () -> new AirdropCrateBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_ORANGE).strength(3.5f, 8.0f).sound(SoundType.WOOD)));

    public static final RegistryObject<Item> AIRDROP_CRATE_ITEM = ITEMS.register("airdrop_crate",
            () -> new BlockItem(AIRDROP_CRATE.get(), new Item.Properties()));

    public static final RegistryObject<Block> SUPPLY_CRATE = BLOCKS.register("supply_crate",
            () -> new SupplyCrateBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_ORANGE).strength(3.0f, 8.0f).sound(SoundType.WOOD)));

    public static final RegistryObject<Item> SUPPLY_CRATE_ITEM = ITEMS.register("supply_crate",
            () -> new BlockItem(SUPPLY_CRATE.get(), new Item.Properties()));

    public static final RegistryObject<BlockEntityType<SupplyCrateBlock.Crate>> SUPPLY_CRATE_TYPE =
            BLOCK_ENTITIES.register("supply_crate",
                    () -> BlockEntityType.Builder.of(SupplyCrateBlock.Crate::new, SUPPLY_CRATE.get(), AIRDROP_CRATE.get()).build(null));

    public static final RegistryObject<Block> HQ_CONSOLE = BLOCKS.register("hq_console",
            () -> new HqConsoleBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).strength(5.0f, 18.0f).sound(SoundType.METAL)));

    public static final RegistryObject<Item> HQ_CONSOLE_ITEM = ITEMS.register("hq_console",
            () -> new BlockItem(HQ_CONSOLE.get(), new Item.Properties()));

    public static final RegistryObject<Block> GARAGE_PAD = BLOCKS.register("garage_pad",
            () -> new GaragePadBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE).strength(4.0f, 12.0f).sound(SoundType.METAL)));

    public static final RegistryObject<Item> GARAGE_PAD_ITEM = ITEMS.register("garage_pad",
            () -> new BlockItem(GARAGE_PAD.get(), new Item.Properties()));

    public static final RegistryObject<Block> BARRACKS_POST = BLOCKS.register("barracks_post",
            () -> new BarracksPostBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GREEN).strength(4.0f, 10.0f).sound(SoundType.METAL)));

    public static final RegistryObject<Item> BARRACKS_POST_ITEM = ITEMS.register("barracks_post",
            () -> new BlockItem(BARRACKS_POST.get(), new Item.Properties()));

    public static final RegistryObject<Block> CONTROL_POINT_BEACON = BLOCKS.register("control_point_beacon",
            () -> new ControlPointBeaconBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_YELLOW).strength(6.0f, 36.0f).sound(SoundType.METAL).lightLevel(s -> 10)));

    public static final RegistryObject<Item> CONTROL_POINT_BEACON_ITEM = ITEMS.register("control_point_beacon",
            () -> new BlockItem(CONTROL_POINT_BEACON.get(), new Item.Properties()));

    private ModBlocks() {}
}
