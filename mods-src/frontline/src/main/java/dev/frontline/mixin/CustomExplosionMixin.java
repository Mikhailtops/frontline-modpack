package dev.frontline.mixin;

import dev.frontline.factions.FactionProtection;
import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "com.atsuishio.superbwarfare.tools.CustomExplosion", remap = false)
public abstract class CustomExplosionMixin {
    @Shadow(remap = false) @Final
    private Level level;

    @ModifyVariable(method = "processBlockList", at = @At("HEAD"), argsOnly = true, remap = false)
    private Collection<? extends BlockPos> frontline$filterProtectedBlocks(Collection<? extends BlockPos> blocks) {
        if (this.level instanceof ServerLevel serverLevel && blocks != null && !blocks.isEmpty()) {
            return FactionProtection.filterAndRecordBlocks(serverLevel, blocks);
        }
        return blocks;
    }
}
