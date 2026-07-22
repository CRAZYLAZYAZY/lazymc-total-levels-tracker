package com.lazymc.totallevelstracker.mixin;

import com.lazymc.totallevelstracker.TotalLevelsTrackerMod;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Only positive amounts count toward the lifetime total. Enchanting costs go through
 * applyEnchantmentCosts(), which decrements experienceLevel directly and never calls this method
 * - so enchanting/anvil use is naturally invisible to this mod without any extra filtering.
 */
@Mixin(PlayerEntity.class)
public abstract class ExperienceGainMixin {
    @Inject(method = "addExperience", at = @At("HEAD"))
    private void totallevelstracker$trackGain(int amount, CallbackInfo ci) {
        if (amount <= 0) return;
        PlayerEntity self = (PlayerEntity) (Object) this;
        if (!(self instanceof ServerPlayerEntity serverPlayer)) return;
        TotalLevelsTrackerMod.addXp(serverPlayer, amount);
    }
}
