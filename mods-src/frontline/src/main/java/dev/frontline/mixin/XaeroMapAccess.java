package dev.frontline.mixin;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;
import xaero.map.gui.dropdown.rightclick.GuiRightClickMenu;

@Pseudo
@Mixin(targets = "xaero.map.gui.GuiMap", remap = false)
public interface XaeroMapAccess {
    @Accessor("cameraX") double frontline$cameraX();
    @Accessor("cameraZ") double frontline$cameraZ();
    @Accessor("scale") double frontline$scale();
    @Accessor("lastViewedDimensionId") ResourceKey<Level> frontline$renderedDimension();
    @Accessor("rightClickMenu") GuiRightClickMenu frontline$rightClickMenu();
}
