package dev.frontline.items;

import dev.frontline.Frontline;
import dev.frontline.blocks.ModBlocks;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class ModCreativeTab {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Frontline.ID);

    public static final RegistryObject<CreativeModeTab> FRONTLINE = TABS.register("frontline",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.frontline"))
                    .icon(() -> new ItemStack(ModItems.TERMINAL.get()))
                    .displayItems((params, out) -> {
                        out.accept(ModItems.TERMINAL.get());
                        out.accept(ModItems.COMMAND_TABLET.get());
                        out.accept(ModItems.FIELD_MANUAL.get());
                        out.accept(ModItems.GRAD_BEACON.get());
                        out.accept(ModItems.AIRSTRIKE_BEACON.get());
                        out.accept(ModItems.WALLET.get());
                        out.accept(ModItems.BLACK_BOX.get());
                        out.accept(ModBlocks.HQ_CONSOLE_ITEM.get());
                        out.accept(ModBlocks.GARAGE_PAD_ITEM.get());
                        out.accept(ModBlocks.BARRACKS_POST_ITEM.get());
                        out.accept(ModBlocks.CONTROL_POINT_BEACON_ITEM.get());
                        out.accept(ModBlocks.RADIO_TOWER_ITEM.get());
                        out.accept(ModBlocks.SIREN_BOX_ITEM.get());
                        out.accept(ModBlocks.AIRDROP_CRATE_ITEM.get());
                        out.accept(CreditItems.CREDIT_1.get());
                        out.accept(CreditItems.CREDIT_5.get());
                        out.accept(CreditItems.CREDIT_10.get());
                        out.accept(CreditItems.CREDIT_50.get());
                        out.accept(CreditItems.CREDIT_100.get());
                        out.accept(CreditItems.CREDIT_500.get());
                    })
                    .build());

    private ModCreativeTab() {}
}
