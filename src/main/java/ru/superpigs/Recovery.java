package ru.superpigs;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.BedBlock;

/**
 * Потеря сознания, переноска и отдых. Сесть на игрока ваниль не позволяет, поэтому
 * переносимую свинью каждый тик перемещаем над головой хозяина. Это та же самая
 * сущность, так что копии появиться неоткуда.
 */
public final class Recovery {
    private Recovery() {}

    public static void faint(Pig pig) {
        pig.stopRiding();
        pig.ejectPassengers();
        pig.setHealth(1.0F);
        pig.clearFire();
        pig.addTag(PigTraits.FAINTED);
        pig.removeTag(PigTraits.COMBAT);
        pig.getNavigation().stop();
        pig.setNoAi(true);
        pig.setGlowingTag(true);
    }

    static void wake(Pig pig) {
        pig.removeTag(PigTraits.FAINTED);
        pig.removeTag(PigTraits.CARRIED);
        pig.removeTag(PigTraits.WAITING);
        PigTraits.clear(pig, PigTraits.REST_UNTIL);
        PigTraits.clear(pig, PigTraits.BED);
        PigTraits.clear(pig, PigTraits.WILD_UNTIL);
        pig.setNoAi(false);
        pig.setGlowingTag(false);
        pig.setHealth(pig.getMaxHealth());
    }

    /** Вызывается для каждого загруженного компаньона без сознания. */
    public static void tick(ServerLevel level, Pig pig, ServerPlayer owner) {
        pig.setHealth(1.0F);
        if (PigTraits.has(pig, PigTraits.CARRIED)) {
            if (owner == null || !owner.isAlive() || owner.level() != level) {
                pig.removeTag(PigTraits.CARRIED);
            } else {
                pig.teleportTo(owner.getX(), owner.getY() + 2.1, owner.getZ());
            }
            return;
        }

        Long until = PigTraits.number(pig, PigTraits.REST_UNTIL);
        BlockPos bed = PigTraits.position(pig, PigTraits.BED);
        if (until == null || bed == null) return;

        if (!(level.getBlockState(bed).getBlock() instanceof BedBlock)) {
            PigTraits.clear(pig, PigTraits.REST_UNTIL);
            PigTraits.clear(pig, PigTraits.BED);
            tell(owner, PigTraits.name(pig) + " остался без кровати. Отдых нужно начать заново.", ChatFormatting.RED);
        } else if (level.getGameTime() >= until) {
            wake(pig);
            tell(owner, PigTraits.name(pig) + " выспался и снова с тобой!", ChatFormatting.GREEN);
        }
    }

    public static void putOnBed(ServerLevel level, ServerPlayer player, Pig pig, BlockPos bed) {
        pig.removeTag(PigTraits.CARRIED);
        pig.teleportTo(bed.getX() + 0.5, bed.getY() + 0.5625, bed.getZ() + 0.5);
        PigTraits.set(pig, PigTraits.BED, bed.asLong());
        PigTraits.set(pig, PigTraits.REST_UNTIL, level.getGameTime() + Config.restDays * 24_000L);
        tell(player, PigTraits.name(pig) + " устроился отдыхать. Игровых дней отдыха: " + Config.restDays + ".", ChatFormatting.GREEN);
    }

    private static void tell(ServerPlayer player, String text, ChatFormatting color) {
        if (player != null) player.sendSystemMessage(Component.literal(text).withStyle(color));
    }
}
