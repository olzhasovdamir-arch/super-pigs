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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.entity.EntityTypeTest;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class SuperPigs implements ModInitializer {
    public static final String MOD_ID = "superpigs";
    /** Средний интервал самостоятельной реплики на одного компаньона: около 5 минут. */
    private static final int CHATTER_CHANCE = 1200;
    private static final Set<UUID> TOUCHED_LAVA = new HashSet<>();
    /** Не чаще одной самостоятельной реплики в 3 минуты на игрока, сколько бы ни было свиней. */
    private static final Map<UUID, Integer> NEXT_CHATTER = new HashMap<>();
    private static int ticks;

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(OpenDialoguePayload.TYPE, OpenDialoguePayload.CODEC);

        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Pig pig) PigTraits.initialize(pig);
        });

        // Обычные действия (кормить, седлать, поводок, ехать верхом) не перехватываем.
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(entity instanceof Pig pig) || hand != InteractionHand.MAIN_HAND || player.isSpectator()
                    || !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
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
            return InteractionResult.SUCCESS; // чтобы игрок не лёг спать вместе со свиньёй
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (!(entity instanceof Pig pig)) return true;
            if (PigTraits.has(pig, PigTraits.FAINTED) && !source.is(DamageTypes.GENERIC_KILL)
                    && !source.is(DamageTypes.FELL_OUT_OF_WORLD)) return false;
            if (source.is(DamageTypes.LAVA)) {
                TOUCHED_LAVA.add(pig.getUUID());
                return false;
            }
            return true;
        });

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (!(entity instanceof Pig pig) || !(pig.level() instanceof ServerLevel level)) return true;
            MinecraftServer server = level.getServer();
            CompanionData data = CompanionData.get(server);
            UUID ownerId = data.ownerOf(pig.getUUID());
            if (ownerId == null) return true;
            // /kill остаётся у администратора последним средством.
            if (source.is(DamageTypes.GENERIC_KILL)) {
                data.remove(pig.getUUID());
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
        });

        ServerTickEvents.END_SERVER_TICK.register(SuperPigs::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TOUCHED_LAVA.clear();
            NEXT_CHATTER.clear();
            CompanionAI.reset();
            ticks = 0;
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> Dialogue.register(dispatcher));
    }

    private static void tick(MinecraftServer server) {
        ticks++;

        // Лава поджигает свинью отдельно от урона, поэтому тушим в конце тика.
        for (UUID id : TOUCHED_LAVA) {
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(id) instanceof Pig pig) pig.clearFire();
            }
        }
        TOUCHED_LAVA.clear();

        if (ticks % 20 == 0) {
            for (ServerLevel level : server.getAllLevels()) {
                for (Pig pig : level.getEntities(EntityTypeTest.forClass(Pig.class), Entity::isAlive)) {
                    // Свинью без сознания, которой больше нет в списке, будим: иначе она застрянет навсегда.
                    if (PigTraits.has(pig, PigTraits.FAINTED)
                            && CompanionData.get(server).ownerOf(pig.getUUID()) == null) {
                        Recovery.wake(pig);
                    }
                    if (!PigTraits.has(pig, PigTraits.FAINTED) && pig.getHealth() < pig.getMaxHealth()) {
                        pig.heal(1.0F);
                    }
                }
            }
        }

        CompanionData data = CompanionData.get(server);
        for (UUID id : data.allPigs()) {
            UUID ownerId = data.ownerOf(id);
            for (ServerLevel level : server.getAllLevels()) {
                if (!(level.getEntity(id) instanceof Pig pig) || !pig.isAlive()) continue;
                ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
                if (PigTraits.has(pig, PigTraits.FAINTED)) {
                    Recovery.tick(level, pig, owner);
                } else if (ticks % CompanionAI.PERIOD == 0) {
                    CompanionAI.tick(level, pig, owner);
                    if (owner != null && owner.level() == level && pig.distanceTo(owner) < 8.0
                            && ticks >= NEXT_CHATTER.getOrDefault(ownerId, 0)
                            && pig.getRandom().nextInt(CHATTER_CHANCE) == 0) {
                        NEXT_CHATTER.put(ownerId, ticks + 3600);
                        Dialogue.chatter(owner, pig);
                    }
                }
                break;
            }
        }
    }
}
