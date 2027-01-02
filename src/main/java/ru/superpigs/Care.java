package ru.superpigs;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Забота о свинье и то, что свинья даёт взамен. */
public final class Care {
    private static final Map<UUID, Integer> NEXT_CHATTER = new HashMap<>();
    private static final Map<UUID, Integer> NEXT_GIFT = new HashMap<>();

    private Care() {}

    public static void reset() {
        NEXT_CHATTER.clear();
        NEXT_GIFT.clear();
    }

    public static boolean isTreat(ItemStack stack) {
        String id = stack.getItem().getDescriptionId();
        return id.equals("item.minecraft.golden_apple") || id.equals("item.minecraft.enchanted_golden_apple");
    }

    private static boolean foreign(ServerPlayer player, Pig pig) {
        UUID owner = CompanionData.get(player.level().getServer()).ownerOf(pig.getUUID());
        if (owner == null || owner.equals(player.getUUID())) return false;
        tell(player, "Это не твой компаньон.", ChatFormatting.RED);
        return true;
    }

    public static void equip(ServerPlayer player, Pig pig, ItemStack held) {
        Helmet helmet = Helmet.of(held);
        if (helmet == null || pig.isBaby() || PigTraits.has(pig, PigTraits.FAINTED) || foreign(player, pig)) return;
        ItemStack old = pig.getItemBySlot(EquipmentSlot.HEAD).copy();
        pig.setItemSlot(EquipmentSlot.HEAD, held.copyWithCount(1));
        pig.setGuaranteedDrop(EquipmentSlot.HEAD);
        // Старый шлем меняется местами с новым, как при надевании брони на себя.
        if (!old.isEmpty()) player.setItemSlot(EquipmentSlot.MAINHAND, old);
        else if (!player.getAbilities().instabuild) held.shrink(1);
        PigTraits.initialize(pig);
        Attachments.say(pig, Phrases.pick(Phrases.HELMET));
        pig.playAmbientSound();
        tell(player, PigTraits.name(pig) + ": " + helmet.title + " шлем надет.", ChatFormatting.GREEN);
    }

    /** true, если шлем был и его сняли. */
    public static boolean unequip(ServerPlayer player, Pig pig) {
        ItemStack old = pig.getItemBySlot(EquipmentSlot.HEAD).copy();
        if (old.isEmpty() || foreign(player, pig)) return false;
        if (!player.getMainHandItem().isEmpty()) {
            tell(player, "Освободи руку, чтобы забрать шлем.", ChatFormatting.RED);
            return false;
        }
        pig.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.MAINHAND, old);
        PigTraits.initialize(pig);
        if (pig.getHealth() > pig.getMaxHealth()) pig.setHealth(pig.getMaxHealth());
        return true;
    }

    /** Золотое яблоко: полное лечение и +50% урона на 3 минуты, зачарованное на 10. */
    public static void treat(ServerPlayer player, Pig pig, ItemStack held) {
        if (!isTreat(held) || PigTraits.has(pig, PigTraits.FAINTED)) return;
        boolean enchanted = held.getItem().getDescriptionId().endsWith("enchanted_golden_apple");
        Long active = PigTraits.number(pig, PigTraits.BUFF_UNTIL);
        boolean fresh = active == null || pig.level().getGameTime() >= active;
        if (fresh && player.getUUID().equals(CompanionData.get(player.level().getServer()).ownerOf(pig.getUUID()))) {
            Friendship.add(pig, player, 25);
        }
        PigTraits.set(pig, PigTraits.BUFF_UNTIL, pig.level().getGameTime() + (enchanted ? 12_000L : 3_600L));
        pig.setHealth(pig.getMaxHealth());
        if (!player.getAbilities().instabuild) held.shrink(1);
        Attachments.say(pig, "Я чувствую СИЛУ!");
        pig.playAmbientSound();
    }

    /** Раз в 5 тиков для каждого загруженного компаньона в сознании. */
    public static void tick(MinecraftServer server, ServerLevel level, Pig pig, ServerPlayer owner, int ticks) {
        if (owner == null || !owner.isAlive() || owner.isSpectator()) return;
        boolean follows = !PigTraits.has(pig, PigTraits.WAITING);

        if (owner.level() != level) {
            followToDimension(server, pig, owner, follows);
            return;
        }
        Battle.ride(level, pig, owner);
        if (ticks % 20 == 0) Battle.bosses(server, level, pig, owner);
        // Очко дружбы за каждую минуту рядом.
        if (ticks % 1200 == 0 && pig.distanceTo(owner) <= 16.0) Friendship.add(pig, owner, 1);
        if (ticks % 100 == 0 && pig.distanceTo(owner) <= 16.0) {
            if (level.dimension() == Level.NETHER) Friendship.remember(pig, owner, "nether", 50);
            if (level.dimension() == Level.END) Friendship.remember(pig, owner, "end", 50);
        }
        if (pig.distanceTo(owner) > 12.0) return;

        if (ticks % 40 == 0) aura(server, level, pig, owner);

        UUID id = owner.getUUID();
        if (Config.chatterMinutes > 0) {
            int interval = Config.chatterMinutes * 1200;
            if (ticks >= NEXT_CHATTER.computeIfAbsent(id, key -> ticks + interval / 2)) {
                NEXT_CHATTER.put(id, ticks + interval * 3 / 4 + pig.getRandom().nextInt(interval / 2));
                Attachments.say(pig, Phrases.say(pig));
                pig.playAmbientSound();
            }
        }
        if (Config.giftMinutes > 0 && follows) {
            int interval = Config.giftMinutes * 1200;
            if (ticks >= NEXT_GIFT.computeIfAbsent(id, key -> ticks + interval)) {
                NEXT_GIFT.put(id, ticks + interval);
                gift(server, level, pig, owner);
            }
        }
    }

    /** Компаньон сам проходит за хозяином в Незер, Энд и обратно. */
    private static void followToDimension(MinecraftServer server, Pig pig, ServerPlayer owner, boolean follows) {
        if (!follows || pig.isVehicle() || pig.isPassenger() || pig.isLeashed()
                || !(owner.level() instanceof ServerLevel target)) return;
        // Пока хозяин стоит в портале, ждём: иначе свинья улетит обратно.
        if (target.getBlockState(owner.blockPosition()).getBlock().getDescriptionId().contains("portal")) return;
        Vanilla.run(server, target, String.format(Locale.ROOT, "tp %s %.3f %.3f %.3f",
                pig.getUUID(), owner.getX(), owner.getY(), owner.getZ()));
    }

    /** Лучшие шлемы помогают и хозяину. Это смысл свиньи в поздней игре. */
    private static void aura(MinecraftServer server, ServerLevel level, Pig pig, ServerPlayer owner) {
        Helmet helmet = Helmet.on(pig);
        if (helmet == null) return;
        switch (helmet) {
            case GOLDEN -> pig.heal(2.0F);
            case TURTLE -> effect(server, level, owner, "water_breathing");
            case DIAMOND -> effect(server, level, owner, "resistance");
            case NETHERITE -> {
                effect(server, level, owner, "resistance");
                effect(server, level, owner, "fire_resistance");
            }
            default -> { }
        }
    }

    private static void effect(MinecraftServer server, ServerLevel level, ServerPlayer owner, String effect) {
        Vanilla.run(server, level, "effect give " + owner.getUUID() + " minecraft:" + effect + " 4 0 true");
    }

    /** Находки зависят от измерения, а редкие тем чаще, чем лучше шлем. */
    private static void gift(MinecraftServer server, ServerLevel level, Pig pig, ServerPlayer owner) {
        boolean rare = pig.getRandom().nextInt(100) < 3 + Helmet.tier(pig) * 2;
        String[] pool;
        if (level.dimension() == Level.NETHER) {
            pool = rare ? new String[]{"netherite_scrap 1", "blaze_rod 2"}
                    : new String[]{"gold_nugget 5", "quartz 4", "magma_cream 1", "glowstone_dust 3"};
        } else if (level.dimension() == Level.END) {
            pool = rare ? new String[]{"shulker_shell 1", "diamond 2"}
                    : new String[]{"ender_pearl 1", "chorus_fruit 3", "popped_chorus_fruit 3"};
        } else {
            pool = rare ? new String[]{"diamond 1", "emerald 3", "golden_apple 1"}
                    : new String[]{"carrot 3", "potato 3", "bread 1", "iron_nugget 5", "brown_mushroom 2"};
        }
        Vanilla.run(server, level, "give " + owner.getUUID() + " minecraft:" + pool[pig.getRandom().nextInt(pool.length)]);
        Attachments.say(pig, Phrases.pick(Phrases.GIFT));
        pig.playAmbientSound();
    }

    private static void tell(ServerPlayer player, String text, ChatFormatting color) {
        player.sendSystemMessage(Component.literal(text).withStyle(color));
    }
}
