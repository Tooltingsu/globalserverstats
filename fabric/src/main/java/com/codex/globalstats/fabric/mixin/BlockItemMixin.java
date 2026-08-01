package com.codex.globalstats.fabric.mixin;

import com.codex.globalstats.fabric.GlobalStatsFabricMod;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.util.ActionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
public abstract class BlockItemMixin {
    @Inject(method = "place", at = @At("RETURN"))
    private void globalServerStats$afterPlace(ItemPlacementContext context, CallbackInfoReturnable<ActionResult> cir) {
        if (!context.getWorld().isClient() && cir.getReturnValue().isAccepted()) {
            GlobalStatsFabricMod.recordPlaced(context.getPlayer());
        }
    }
}
