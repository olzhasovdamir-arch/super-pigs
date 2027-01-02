package ru.superpigs;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.entity.EntityTypeTest;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class SuperPigs implements ModInitializer {
    public static final String MOD_ID = "superpigs";
    private static final Set<UUID> TOUCHED_LAVA = new HashSet<>();
    private static int ticks;

    @Override
    public void onInitialize() {
        Config.load();
        PayloadTypeRegistry.clientboundPlay().register(OpenDialoguePayload.TYPE, OpenDialoguePayload.CODEC);

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Pig pig) {
                PigTraits.initialize(pig);
            } else if (entity.entityTags().contains(Attachments.PART)) {
                Attachments.seen(entity);
            }
        });

        // Еду, седло и поводок не перехватываем.
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(entity instanceof Pig pig) || hand != InteractionHand.MAIN_HAND || player.isSpectator()) {
                return InteractionResult.PASS;
            }
            ItemStack held = player.getMainHandItem();
            if (Helmet.of(held) != null && !pig.isBaby() && !player.isShiftKeyDown()) {
                if (player instanceof ServerPlayer serverPlayer) Care.equip(serverPlayer, pig, held);
                return InteractionResult.SUCCESS;
            }
            if (Care.isTreat(held)) {
                if (player instanceof ServerPlayer serverPlayer) Care.treat(serverPlayer, pig, held);
                return InteractionResult.SUCCESS;
            }
            if (!held.isEmpty()) return InteractionResult.PASS;
            boolean saddled = !pig.getItemBySlot(EquipmentSlot.SADDLE).isEmpty();
            if (saddled && !player.isShiftKeyDown()) return InteractionResult.PASS;
            if (player instanceof ServerPlayer serverPlayer) Dialogue.open(serverPlayer, pig);
            return InteractionResult.SUCCESS;
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer serverPlayer)
                    || !(level instanceof ServerLevel serverLevel)
                    || !(level.getBlockState(hit.getBlockPos()).getBlock() instanceof BedBlock)) {
                return InteractionResult.PASS;
            }
            Pig carried = Dialogue.carriedBy(serverPlayer);
            if (carried == null) return InteractionResult.PASS;
            Recovery.putOnBed(serverLevel, serverPlayer, carried, hit.getBlockPos());
            return InteractionResult.SUCCESS;
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer player) {
                if (source.getEntity() instanceof Mob attacker) CompanionAI.alarm(player, attacker);
                return true;
            }
            if (!(entity instanceof Pig pig)) return true;
            return allowPigDamage(pig, source);
        });

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof Pig pig) || !(pig.level() instanceof ServerLevel level)) return true;
            return allowPigDeath(level, pig, source);
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(entity instanceof Mob) || !(entity.level() instanceof ServerLevel level)) return;
            CompanionData data = CompanionData.get(level.getServer());
            if (source.getEntity() instanceof Pig pig) {
                Attachments.say(pig, Phrases.pick(Phrases.VICTORY));
                UUID owner = data.ownerOf(pig.getUUID());
                if (owner != null && entity instanceof Enemy) {
                    Friendship.add(pig, level.getServer().getPlayerList().getPlayer(owner), 3);
                }
            } else if (source.getEntity() instanceof ServerPlayer player && entity instanceof Enemy) {
                // Бой плечом к плечу: враг убит хозяином, а свинья рядом.
                for (UUID id : data.companionsOf(player.getUUID()).keySet()) {
                    if (level.getEntity(id) instanceof Pig pig && pig.distanceTo(entity) <= 16.0) {
                        Friendship.add(pig, player, 1);
                    }
                }
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(SuperPigs::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TOUCHED_LAVA.clear();
            CompanionAI.reset();
            Care.reset();
            Battle.reset();
            Attachments.reset();
            ticks = 0;
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> Dialogue.register(dispatcher));
    }

    private static boolean unstoppable(DamageSource source) {
        return source.is(DamageTypes.GENERIC_KILL) || source.is(DamageTypes.FELL_OUT_OF_WORLD);
    }

    private static boolean allowPigDamage(Pig pig, DamageSource source) {
        if (PigTraits.has(pig, PigTraits.FAINTED) && !unstoppable(source)) {
            // Дикую лежачую свинью игрок может добить: иначе не добыть свинину.
            return PigTraits.number(pig, PigTraits.WILD_UNTIL) != null && source.getEntity() instanceof Player;
        }
        if (source.is(DamageTypes.FALL) && CompanionAI.isPouncing(pig)) return false;
        if (source.is(DamageTypes.LAVA)) {
            TOUCHED_LAVA.add(pig.getUUID());
            return false;
        }
        if (Helmet.on(pig) == Helmet.NETHERITE && source.is(DamageTypeTags.IS_FIRE)) {
            TOUCHED_LAVA.add(pig.getUUID());
            return false;
        }
        return true;
    }

    private static boolean allowPigDeath(ServerLevel level, Pig pig, DamageSource source) {
        MinecraftServer server = level.getServer();
        CompanionData data = CompanionData.get(server);
        UUID ownerId = data.ownerOf(pig.getUUID());
        if (ownerId == null) {
            if (!Config.wildPigsFaint || unstoppable(source) || source.getEntity() instanceof Player) return true;
            Recovery.faint(pig);
            PigTraits.set(pig, PigTraits.WILD_UNTIL, level.getGameTime() + Config.wildWakeSeconds * 20L);
            return false;
        }
        if (source.is(DamageTypes.GENERIC_KILL)) {
            data.remove(pig.getUUID());
            Backpacks.spill(level, pig.getUUID(), pig.getX(), pig.getY(), pig.getZ());
            return true;
        }
        Recovery.faint(pig);
        if (source.is(DamageTypes.FELL_OUT_OF_WORLD)) {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
            if (owner != null && owner.level() == level) {
                pig.teleportTo(owner.getX(), owner.getY(), owner.getZ());
            } else {
                pig.teleportTo(pig.getX(), level.getMinY() + 1, pig.getZ());
            }
        }
        return false;
    }

    private static void tick(MinecraftServer server) {
        ticks++;
        CompanionData data = CompanionData.get(server);

        for (UUID id : TOUCHED_LAVA) {
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(id) instanceof Pig pig) pig.clearFire();
            }
        }
        TOUCHED_LAVA.clear();
        CompanionAI.tickPounces(server);

        if (ticks % 20 == 0) {
            for (ServerLevel level : server.getAllLevels()) {
                for (Pig pig : level.getEntities(EntityTypeTest.forClass(Pig.class), Entity::isAlive)) {
                    upkeep(level, data, pig);
                }
            }
        }

        if (ticks % CompanionAI.PERIOD == 0) CompanionAI.tickAlarmed(data);

        for (UUID id : data.allPigs()) {
            UUID ownerId = data.ownerOf(id);
            for (ServerLevel level : server.getAllLevels()) {
                if (!(level.getEntity(id) instanceof Pig pig) || !pig.isAlive()) continue;
                ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
                if (PigTraits.has(pig, PigTraits.FAINTED)) {
                    Recovery.tick(level, pig, owner);
                } else if (ticks % CompanionAI.PERIOD == 0) {
                    // Чужой всадник не должен управлять компаньоном.
                    if (pig.getFirstPassenger() instanceof Player rider && !rider.getUUID().equals(ownerId)) {
                        pig.ejectPassengers();
                    }
                    CompanionAI.tick(level, pig, owner);
                    Care.tick(server, level, pig, owner, ticks);
                }
                break;
            }
        }

        Attachments.tick(server);
    }

    /** Раз в секунду для каждой свиньи: здоровье и пробуждение диких. */
    private static void upkeep(ServerLevel level, CompanionData data, Pig pig) {
        PigTraits.initialize(pig);
        boolean companion = data.ownerOf(pig.getUUID()) != null;
        Backpacks.mark(pig, companion);
        AttributeInstance speed = pig.getAttribute(Attributes.MOVEMENT_SPEED);
        // Метка sp_bond_ есть только у тех, кто хоть раз был компаньоном.
        if (speed != null && PigTraits.value(pig, "sp_bond_") != null) {
            double wanted = companion ? 0.25 + 0.01 * (Friendship.level(pig) - 1) : 0.25;
            if (speed.getBaseValue() != wanted) speed.setBaseValue(wanted);
        }
        if (PigTraits.has(pig, PigTraits.FAINTED)) {
            if (data.ownerOf(pig.getUUID()) == null) {
                Long until = PigTraits.number(pig, PigTraits.WILD_UNTIL);
                if (until == null || level.getGameTime() >= until) Recovery.wake(pig);
            }
        } else if (pig.getHealth() < pig.getMaxHealth()) {
            pig.heal(1.0F);
        }
    }
}
