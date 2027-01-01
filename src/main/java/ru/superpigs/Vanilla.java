package ru.superpigs;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** Тихое выполнение ванильной команды от имени сервера. */
final class Vanilla {
    private Vanilla() {}

    static void run(MinecraftServer server, ServerLevel level, String command) {
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withLevel(level).withSuppressedOutput(), command);
    }
}
