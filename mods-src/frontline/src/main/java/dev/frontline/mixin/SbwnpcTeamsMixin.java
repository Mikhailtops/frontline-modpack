package dev.frontline.mixin;

import dev.frontline.squads.CombinedArmsManager;
import dev.frontline.squads.SquadCommandManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.sbwnpc.squad.team.SquadTeams", remap = false)
public abstract class SbwnpcTeamsMixin {
    @Inject(method = "factionOf", at = @At("HEAD"), cancellable = true, remap = false)
    private void frontline$factionOf(Entity entity, CallbackInfoReturnable<Object> result) {
        Object faction = CombinedArmsManager.nativeFaction(CombinedArmsManager.factionOf(entity));
        if (faction != null) result.setReturnValue(faction);
    }

    @Inject(method = "isHostile", at = @At("HEAD"), cancellable = true, remap = false)
    private void frontline$isHostile(Entity first, Entity second, CallbackInfoReturnable<Boolean> result) {
        Boolean hostile = CombinedArmsManager.hostility(first, second);
        if (hostile != null) result.setReturnValue(hostile);
    }

    @Inject(method = "sameSide", at = @At("HEAD"), cancellable = true, remap = false)
    private void frontline$sameSide(Entity first, Entity second, CallbackInfoReturnable<Boolean> result) {
        Boolean hostile = CombinedArmsManager.hostility(first, second);
        if (hostile != null) result.setReturnValue(!hostile);
    }

    @Inject(method = "assign", at = @At("RETURN"), remap = false)
    private void frontline$keepTeam(Entity entity, @Coerce Object faction, CallbackInfo callback) {
        if (entity.getTags().contains(CombinedArmsManager.UNIT_TAG) && entity.level() instanceof ServerLevel level) {
            SquadCommandManager.assignEntityTeam(level.getServer(), entity, CombinedArmsManager.factionOf(entity));
        }
    }
}
