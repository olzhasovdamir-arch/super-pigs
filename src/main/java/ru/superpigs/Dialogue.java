package ru.superpigs;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Серверная часть разговора: команды проверяют права, окно на клиенте только их вызывает. */
public final class Dialogue {
    private static final Map<UUID, UUID> SELECTED = new HashMap<>();
    private static final Map<UUID, String> REPLIES = new HashMap<>();
    private static final double REACH_SQR = 8.0 * 8.0;

    private Dialogue() {}

    /** ПКМ по свинье: окно, а для клиента без мода меню в чате. */
    public static void open(ServerPlayer player, Pig pig) {
        SELECTED.put(player.getUUID(), pig.getUUID());
        String line;
        if (!PigTraits.has(pig, PigTraits.FAINTED)) {
            line = PigTraits.personality(pig).greeting();
        } else if (PigTraits.number(pig, PigTraits.WILD_UNTIL) != null) {
            line = "...(без сознания, скоро придёт в себя)";
        } else if (PigTraits.number(pig, PigTraits.REST_UNTIL) != null) {
            line = "Хр-р... (отдыхает на кровати; если поднять, отдых начнётся заново)";
        } else {
            line = "...(без сознания, его нужно отнести на кровать)";
        }
        if (hasWindow(player)) {
            send(player, pig, true, line);
            return;
        }
        say(player, PigTraits.name(pig) + ": «" + line + "»", ChatFormatting.GOLD);
        for (OpenDialoguePayload.Option option : options(player, pig)) option(player, option);
    }

    private static boolean hasWindow(ServerPlayer player) {
        return ServerPlayNetworking.canSend(player, OpenDialoguePayload.TYPE);
    }

    private static void send(ServerPlayer player, Pig pig, boolean open, String line) {
        String title = PigTraits.personality(pig).displayName();
        if (player.getUUID().equals(owner(player, pig))) title += " · ур. " + Friendship.level(pig);
        ServerPlayNetworking.send(player, new OpenDialoguePayload(open, pig.getId(), PigTraits.name(pig),
                title, line, options(player, pig)));
    }

    /** Какие кнопки доступны, решает только сервер. */
    private static List<OpenDialoguePayload.Option> options(ServerPlayer player, Pig pig) {
        UUID owner = owner(player, pig);
        boolean mine = player.getUUID().equals(owner);
        List<OpenDialoguePayload.Option> options = new ArrayList<>();
        if (mine) add(options, "Рюкзак", "backpack");
        if (PigTraits.has(pig, PigTraits.FAINTED)) {
            if (mine && !PigTraits.has(pig, PigTraits.CARRIED)) add(options, "Взять на руки", "carry");
            return options;
        }
        if (Helmet.on(pig) != null && (mine || owner == null)) add(options, "Снять шлем", "unhelmet");
        if (owner == null) {
            add(options, "Давай дружить!", "friend");
        } else if (mine) {
            boolean waiting = PigTraits.has(pig, PigTraits.WAITING);
            boolean combat = PigTraits.has(pig, PigTraits.COMBAT);
            if (waiting || combat) add(options, "Следуй за мной", "follow");
            if (!waiting) add(options, "Оставайся здесь", "wait");
            if (!combat) add(options, "Помоги мне сражаться", "help");
        }
        add(options, "Давай поговорим", "talk");
        add(options, "Расскажи о себе", "about");
        if (mine) add(options, "Отпустить", "release");
        return options;
    }

    private static void add(List<OpenDialoguePayload.Option> options, String label, String command) {
        options.add(new OpenDialoguePayload.Option(label, command));
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("superpigs");
        action(root, "friend", Dialogue::befriend);
        action(root, "talk", (player, pig) -> speak(player, pig, Phrases.say(pig)));
        action(root, "unhelmet", (player, pig) -> {
            if (Care.unequip(player, pig)) speak(player, pig, "Уши на свободе!");
        });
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
        action(root, "backpack", (player, pig) -> {
            if (player.getUUID().equals(owner(player, pig))) Backpacks.open(player, pig);
        });

        // Список и «забыть» нужны, если компаньон пропал (например, молния превратила его в пиглина).
        root.then(Commands.literal("list").executes(ctx -> list(ctx.getSource().getPlayerOrException())));
        LiteralArgumentBuilder<CommandSourceStack> forget = Commands.literal("forget");
        for (int i = 1; i <= 64; i++) {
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
        REPLIES.remove(player.getUUID());
        body.accept(player, pig);
        String reply = REPLIES.remove(player.getUUID());
        if (reply != null && hasWindow(player)) send(player, pig, false, reply);
        return 1;
    }

    private static BiConsumer<ServerPlayer, Pig> owned(BiConsumer<ServerPlayer, Pig> body) {
        return (player, pig) -> {
            if (!player.getUUID().equals(owner(player, pig))) {
                reply(player, "Это не твой компаньон.", ChatFormatting.RED);
            } else if (PigTraits.has(pig, PigTraits.FAINTED)) {
                reply(player, "Сначала ему нужно восстановиться.", ChatFormatting.RED);
            } else {
                body.accept(player, pig);
            }
        };
    }

    private static void befriend(ServerPlayer player, Pig pig) {
        if (PigTraits.has(pig, PigTraits.FAINTED) || owner(player, pig) != null) return;
        if (Config.companionLimit == 0) return;
        if (!data(player).add(pig.getUUID(), player.getUUID(), PigTraits.name(pig))) {
            reply(player, "Больше компаньонов нельзя. Лимит: " + Config.companionLimit + ".", ChatFormatting.RED);
            return;
        }
        pig.removeTag(PigTraits.WAITING);
        pig.removeTag(PigTraits.COMBAT);
        Friendship.bond(pig, player);
        Backpacks.mark(pig, true);
        speak(player, pig, PigTraits.personality(pig).acceptLine());
    }

    private static void about(ServerPlayer player, Pig pig) {
        reply(player, PigTraits.name(pig) + ". Характер: " + PigTraits.personality(pig).displayName()
                + ". Здоровье: " + (int) pig.getHealth() + "/" + (int) pig.getMaxHealth()
                + ". Шлем: " + (Helmet.on(pig) == null ? "нет" : Helmet.on(pig).title)
                + (player.getUUID().equals(owner(player, pig)) ? ". " + Friendship.describe(pig) : ""),
                ChatFormatting.AQUA);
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
        say(player, PigTraits.name(pig) + " у тебя на руках. Нажми ПКМ по кровати.", ChatFormatting.GREEN);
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
            Backpacks.spill(p.level(), released.getUUID(), released.getX(), released.getY(), released.getZ());
            Backpacks.mark(released, false);
            released.removeTag(PigTraits.WAITING);
            released.removeTag(PigTraits.COMBAT);
            speak(p, released, "Пока. Я запомню нашу дружбу.");
        }).accept(player, pig);
    }

    private static int list(ServerPlayer player) {
        Map<UUID, String> mine = data(player).companionsOf(player.getUUID());
        say(player, "Компаньоны: " + mine.size() + "/" + Config.companionLimit, ChatFormatting.GOLD);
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
        Backpacks.spill(player.level(), id, player.getX(), player.getY(), player.getZ());
        say(player, "Слот освобождён. Этот поросёнок больше не твой компаньон.", ChatFormatting.GREEN);
        return 1;
    }

    private static CompanionData data(ServerPlayer player) {
        return CompanionData.get(player.level().getServer());
    }

    private static UUID owner(ServerPlayer player, Pig pig) {
        return data(player).ownerOf(pig.getUUID());
    }

    /** Ответ в разговоре: в окно, а без мода на клиенте в чат. */
    private static void speak(ServerPlayer player, Pig pig, String line) {
        if (hasWindow(player)) REPLIES.put(player.getUUID(), line);
        else say(player, PigTraits.name(pig) + ": «" + line + "»", ChatFormatting.YELLOW);
        pig.playAmbientSound();
    }

    private static void reply(ServerPlayer player, String text, ChatFormatting color) {
        if (hasWindow(player)) REPLIES.put(player.getUUID(), text);
        else say(player, text, color);
    }

    private static void say(ServerPlayer player, String text, ChatFormatting color) {
        player.sendSystemMessage(Component.literal(text).withStyle(color));
    }

    private static void option(ServerPlayer player, OpenDialoguePayload.Option option) {
        Style style = Style.EMPTY.withColor(ChatFormatting.GREEN).withUnderlined(true)
                .withClickEvent(new ClickEvent.RunCommand("/superpigs " + option.command()));
        player.sendSystemMessage(Component.literal("  ▶ " + option.label()).withStyle(style));
    }
}
