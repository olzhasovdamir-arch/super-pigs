package ru.superpigs.mixin;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.superpigs.Backpacks;

/** Своим компаньоном под седлом управляют клавишами, как лошадью, без морковки на удочке. */
@Mixin(Pig.class)
public abstract class PigMixin {
    private boolean superpigs$steerable() {
        Pig pig = (Pig) (Object) this;
        return Backpacks.marked(pig) && !pig.getItemBySlot(EquipmentSlot.SADDLE).isEmpty();
    }

    @Inject(method = "getControllingPassenger", at = @At("HEAD"), cancellable = true)
    private void superpigs$control(CallbackInfoReturnable<LivingEntity> callback) {
        Pig pig = (Pig) (Object) this;
        if (superpigs$steerable() && pig.getFirstPassenger() instanceof Player player) callback.setReturnValue(player);
    }

    @Inject(method = "getRiddenInput", at = @At("HEAD"), cancellable = true)
    private void superpigs$input(Player player, Vec3 input, CallbackInfoReturnable<Vec3> callback) {
        if (!superpigs$steerable()) return;
        double forward = player.zza > 0 ? player.zza : player.zza * 0.4;
        callback.setReturnValue(new Vec3(player.xxa * 0.4, 0.0, forward));
    }

    @Inject(method = "getRiddenSpeed", at = @At("HEAD"), cancellable = true)
    private void superpigs$speed(Player player, CallbackInfoReturnable<Float> callback) {
        if (!superpigs$steerable()) return;
        Pig pig = (Pig) (Object) this;
        callback.setReturnValue((float) (pig.getAttributeValue(Attributes.MOVEMENT_SPEED) * 0.7));
    }
}
