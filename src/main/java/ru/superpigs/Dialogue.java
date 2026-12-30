package ru.superpigs;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.pig.Pig;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Временное меню в чате и команды. Графическое окно будет следующим этапом. */
public final class Dialogue {
    private static final Map<UUID, UUID> SELECTED = new HashMap<>();
    private static final double REACH_SQR = 8.0 * 8.0;

    private Dialogue() {}

    public static void open(ServerPlayer player, Pig pig) {
        SELECTED.put(player.getUUID(), pig.getUUID());
        UUID owner = owner(player, pig);
        boolean mine = player.getUUID().equals(owner);

        say(player, "🐷 " + PigTraits.name(pig), ChatFormatting.GOLD);
        if (PigTraits.has(pig, PigTraits.FAINTED)) {
            say(player, "Поросёнок без сознания.", ChatFormatting.GRAY);
            boolean resting = PigTraits.number(pig, PigTraits.REST_UNTIL) != null;
            if (resting) say(player, "Он отдыхает на кровати.", ChatFormatting.GRAY);
            if (mine) option(player, resting ? "Забрать с кровати (отдых начнётся заново)"
                    : "Взять и отнести к кровати", "carry");
            return;
        }

        say(player, "«" + PigTraits.personality(pig).greeting() + "»", ChatFormatting.GRAY);
        if (owner == null) {
            option(player, "Давай дружить!", "friend");
        } else if (mine) {
            if (PigTraits.has(pig, PigTraits.WAITING) || PigTraits.has(pig, PigTraits.COMBAT)) {
                option(player, "Следуй за мной", "follow");
            }
            if (!PigTraits.has(pig, PigTraits.WAITING)) option(player, "Оставайся здесь", "wait");
            if (!PigTraits.has(pig, PigTraits.COMBAT)) option(player, "Помоги мне сражаться", "help");
        } else {
            say(player, "Этот поросёнок путешествует с другим игроком.", ChatFormatting.GRAY);
        }
        option(player, "Давай поговорим", "talk");
        option(player, "Расскажи о себе", "about");
        if (mine) option(player, "Отпустить", "release");
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("superpigs");
        action(root, "friend", Dialogue::befriend);
        action(root, "talk", (player, pig) -> speak(player, pig, PigTraits.personality(pig).randomLine()));
        action(root, "about", Dialogue::about);
        action(root, "follow", owned((player, pig) -> {
            pig.removeTag(PigTraits.WAITING);
            pig.removeTag(PigTraits.COMBAT);
            speak(player, pig, "Иду за тобой.");
        }));
        action(root, "wait", owned((player, pig) -> {
            pig.addTag(PigTraits.WAITING);
            pig.removeTag(PigTraits.COMBAT);
            PigTraits.set(pig, PigTraits.POST, pig.blockPosition().asLong());
            pig.getNavigation().stop();
            speak(player, pig, "Подожду здесь. Но в обиду тебя не дам.");
        }));
        action(root, "help", owned((player, pig) -> {
            pig.removeTag(PigTraits.WAITING);
            pig.addTag(PigTraits.COMBAT);
            speak(player, pig, "Бьём вместе!");
        }));
        action(root, "carry", Dialogue::carry);
        action(root, "release", Dialogue::release);

        // Список и «забыть» нужны, если компаньон пропал (например, молния превратила его в пиглина).
        root.then(Commands.literal("list").executes(ctx -> list(ctx.getSource().getPlayerOrException())));
        LiteralArgumentBuilder<CommandSourceStack> forget = Commands.literal("forget");
        for (int i = 1; i <= CompanionData.LIMIT; i++) {
            int number = i;
            forget.then(Commands.literal(String.valueOf(number))
                    .executes(ctx -> forget(ctx.getSource().getPlayerOrException(), number)));
        }
        root.then(forget);
        dispatcher.register(root);
    }

    private static void action(LiteralArgumentBuilder<CommandSourceStack> root, String name,
                               BiConsumer<ServerPlayer, Pig> body) {
        root.then(Commands.literal(name).executes(ctx -> run(ctx.getSource(), body)));
    }

    private static int run(CommandSourceStack source, BiConsumer<ServerPlayer, Pig> body)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        UUID id = SELECTED.get(player.getUUID());
        Entity entity = id == null ? null : player.level().getEntity(id);
        if (!(entity instanceof Pig pig) || !pig.isAlive() || player.distanceToSqr(pig) > REACH_SQR) {
            say(player, "Подойди к поросёнку и нажми по нему ПКМ пустой рукой.", ChatFormatting.GRAY);
            return 0;
        }
        body.accept(player, pig);
        return 1;
    }

    private static BiConsumer<ServerPlayer, Pig> owned(BiConsumer<ServerPlayer, Pig> body) {
        return (player, pig) -> {
            if (!player.getUUID().equals(owner(player, pig))) {
                say(player, "Это не твой компаньон.", ChatFormatting.RED);
            } else if (PigTraits.has(pig, PigTraits.FAINTED)) {
                say(player, "Сначала ему нужно восстановиться.", ChatFormatting.RED);
            } else {
                body.accept(player, pig);
            }
        };
    }

    private static void befriend(ServerPlayer player, Pig pig) {
        if (PigTraits.has(pig, PigTraits.FAINTED) || owner(player, pig) != null) return;
        if (!data(player).add(pig.getUUID(), player.getUUID(), PigTraits.name(pig))) {
            say(player, "У тебя уже 10 компаньонов.", ChatFormatting.RED);
            return;
        }
        pig.removeTag(PigTraits.WAITING);
        pig.removeTag(PigTraits.COMBAT);
        speak(player, pig, PigTraits.personality(pig).acceptLine());
    }

    private static void about(ServerPlayer player, Pig pig) {
        say(player, PigTraits.name(pig) + ". Характер: " + PigTraits.personality(pig).displayName()
                + ". Здоровье: " + (int) pig.getHealth() + "/" + (int) pig.getMaxHealth(), ChatFormatting.AQUA);
    }

    private static void carry(ServerPlayer player, Pig pig) {
        if (!player.getUUID().equals(owner(player, pig)) || !PigTraits.has(pig, PigTraits.FAINTED)) return;
        if (carriedBy(player) != null) {
            say(player, "Ты уже несёшь поросёнка.", ChatFormatting.RED);
            return;
        }
        PigTraits.clear(pig, PigTraits.REST_UNTIL);
        PigTraits.clear(pig, PigTraits.BED);
        pig.addTag(PigTraits.CARRIED);
        say(player, "Ты поднял " + PigTraits.name(pig) + ". Нажми ПКМ по кровати.", ChatFormatting.GREEN);
    }

    public static Pig carriedBy(ServerPlayer player) {
        for (UUID id : data(player).companionsOf(player.getUUID()).keySet()) {
            if (player.level().getEntity(id) instanceof Pig pig && PigTraits.has(pig, PigTraits.CARRIED)) {
                return pig;
            }
        }
        return null;
    }

    private static void release(ServerPlayer player, Pig pig) {
        owned((p, released) -> {
            data(p).remove(released.getUUID());
            released.removeTag(PigTraits.WAITING);
            released.removeTag(PigTraits.COMBAT);
            speak(p, released, "Пока. Я запомню нашу дружбу.");
        }).accept(player, pig);
    }

    private static int list(ServerPlayer player) {
        Map<UUID, String> mine = data(player).companionsOf(player.getUUID());
        say(player, "Компаньоны: " + mine.size() + "/" + CompanionData.LIMIT, ChatFormatting.GOLD);
        int number = 1;
        for (String name : mine.values()) say(player, number++ + ". " + name, ChatFormatting.GRAY);
        return mine.size();
    }

    private static int forget(ServerPlayer player, int number) {
        List<UUID> mine = List.copyOf(data(player).companionsOf(player.getUUID()).keySet());
        if (number > mine.size()) return 0;
        UUID id = mine.get(number - 1);
        MinecraftServer server = player.level().getServer();
        boolean loaded = false;
        for (var level : server.getAllLevels()) loaded |= level.getEntity(id) != null;
        if (loaded) {
            say(player, "Этот поросёнок на месте. Отпусти его через диалог.", ChatFormatting.RED);
            return 0;
        }
        data(player).remove(id);
        say(player, "Слот освобождён. Этот поросёнок больше не твой компаньон.", ChatFormatting.GREEN);
        return 1;
    }

    private static CompanionData data(ServerPlayer player) {
        return CompanionData.get(player.level().getServer());
    }

    private static UUID owner(ServerPlayer player, Pig pig) {
        return data(player).ownerOf(pig.getUUID());
    }

    static void speak(ServerPlayer player, Pig pig, String line) {
        say(player, PigTraits.name(pig) + ": «" + line + "»", ChatFormatting.YELLOW);
        pig.playAmbientSound();
    }

    private static void say(ServerPlayer player, String text, ChatFormatting color) {
        player.sendSystemMessage(Component.literal(text).withStyle(color));
    }

    private static void option(ServerPlayer player, String label, String command) {
        Style style = Style.EMPTY.withColor(ChatFormatting.GREEN).withUnderlined(true)
                .withClickEvent(new ClickEvent.RunCommand("/superpigs " + command));
        player.sendSystemMessage(Component.literal("  ▶ " + label).withStyle(style));
    }
}
