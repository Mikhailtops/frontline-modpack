package dev.frontline.loot;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

final class TaczLoot {
    static final ResourceLocation GUN = ResourceLocation.fromNamespaceAndPath("tacz", "modern_kinetic_gun");
    static final ResourceLocation AMMO = ResourceLocation.fromNamespaceAndPath("tacz", "ammo");

    private record Factory(Method index, Method create, Method setId, Method setCount, Method build,
                           Method getGunData, Method getFireModes, Method setFireMode) {
        static Factory load(Class<?> api, String kind) throws ReflectiveOperationException {
            Class<?> builder = Class.forName("com.tacz.guns.api.item.builder." + kind + "ItemBuilder");
            Method index = api.getMethod("getCommon" + kind + "Index", ResourceLocation.class);
            Method getGunData = null;
            Method getFireModes = null;
            Method setFireMode = null;
            if (kind.equals("Gun")) {
                getGunData = Class.forName("com.tacz.guns.resource.index.CommonGunIndex").getMethod("getGunData");
                getFireModes = getGunData.getReturnType().getMethod("getFireModeSet");
                setFireMode = builder.getMethod("setFireMode", Class.forName("com.tacz.guns.api.item.gun.FireMode"));
            }
            return new Factory(index,
                    builder.getMethod("create"), builder.getMethod("setId", ResourceLocation.class),
                    builder.getMethod("setCount", int.class), builder.getMethod("build"),
                    getGunData, getFireModes, setFireMode);
        }

        boolean contains(ResourceLocation id) throws ReflectiveOperationException {
            return ((Optional<?>) index.invoke(null, id)).isPresent();
        }

        ItemStack buildStack(ResourceLocation variant, int count) throws ReflectiveOperationException {
            Object builder = create.invoke(null);
            setId.invoke(builder, variant);
            setCount.invoke(builder, count);
            if (setFireMode != null) {
                var gunIndex = ((Optional<?>) index.invoke(null, variant)).orElse(null);
                if (gunIndex == null) return ItemStack.EMPTY;
                var modes = (List<?>) getFireModes.invoke(getGunData.invoke(gunIndex));
                if (modes == null || modes.isEmpty()) return ItemStack.EMPTY;
                setFireMode.invoke(builder, modes.get(0));
            }
            return (ItemStack) build.invoke(builder);
        }
    }

    private Factory guns;
    private Factory ammo;

    TaczLoot() {
        if (!ModList.get().isLoaded("tacz")) return;
        try {
            Class<?> api = Class.forName("com.tacz.guns.api.TimelessAPI");
            guns = Factory.load(api, "Gun");
            ammo = Factory.load(api, "Ammo");
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("TaCZ loot builders are unavailable.", e);
        }
    }

    boolean contains(ResourceLocation item, ResourceLocation variant) {
        Factory factory = item.equals(GUN) ? guns : ammo;
        if (factory == null || variant == null) return false;
        try {
            return factory.contains(variant);
        } catch (ReflectiveOperationException | LinkageError e) {
            disable(item, e);
            return false;
        }
    }

    ItemStack create(ResourceLocation item, ResourceLocation variant, int count) {
        Factory factory = item.equals(GUN) ? guns : ammo;
        if (factory == null) return ItemStack.EMPTY;
        try {
            return factory.buildStack(variant, count);
        } catch (ReflectiveOperationException | LinkageError e) {
            disable(item, e);
            return ItemStack.EMPTY;
        }
    }

    private void disable(ResourceLocation item, Throwable failure) {
        if (item.equals(GUN)) guns = null;
        else ammo = null;
        LogUtils.getLogger().warn("Disabling loot builder for {}.", item, failure);
    }
}
