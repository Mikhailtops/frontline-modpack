package dev.frontline.mixin;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.sbwnpc.squad.client.renderer.NpcRenderer", remap = false)
public abstract class SbwnpcCrewSkinMixin {
    @Inject(method = "getTextureLocation(Lcom/sbwnpc/squad/entity/NpcEntity;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("HEAD"), cancellable = true, remap = false)
    private void frontline$crewSkin(@Coerce Entity npc, CallbackInfoReturnable<ResourceLocation> result) {
        var team = npc.getTeam();
        if (team == null) return;
        String skin = switch (team.getName()) {
            case "fl_zk" -> "zk_guard";
            case "fl_vf" -> "vf_guard";
            case "fl_sd" -> "sd_guard";
            case "fl_garrison7" -> "g7_rifleman";
            default -> null;
        };
        if (skin != null) {
            result.setReturnValue(ResourceLocation.fromNamespaceAndPath("frontline", "textures/entity/crew/" + skin + ".png"));
        }
    }
}
