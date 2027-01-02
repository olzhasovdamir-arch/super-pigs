package ru.superpigs;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** config/superpigs.properties. Читается при запуске, у хоста мира или на сервере. */
public final class Config {
    private static final Logger LOG = LoggerFactory.getLogger(SuperPigs.MOD_ID);
    public static int companionLimit = 1;
    public static double damageMultiplier = 1.0;
    public static int chatterMinutes = 8;
    public static int giftMinutes = 15;
    public static boolean wildPigsFaint = true;
    public static int wildWakeSeconds = 60;
    public static int defendRadius = 24;
    public static int restDays = 3;
    public static double friendshipSpeed = 1.0;

    private Config() {}

    public static void load() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("superpigs.properties");
        Properties values = new Properties();
        try {
            if (Files.exists(file)) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    values.load(reader);
                }
            }
            companionLimit = number(values, "companionLimit", companionLimit, 0, 64);
            damageMultiplier = decimal(values, "damageMultiplier", damageMultiplier);
            chatterMinutes = number(values, "chatterMinutes", chatterMinutes, 0, 600);
            giftMinutes = number(values, "giftMinutes", giftMinutes, 0, 600);
            wildPigsFaint = Boolean.parseBoolean(values.getProperty("wildPigsFaint", "true").trim());
            wildWakeSeconds = number(values, "wildWakeSeconds", wildWakeSeconds, 5, 3600);
            defendRadius = number(values, "defendRadius", defendRadius, 0, 48);
            restDays = number(values, "restDays", restDays, 0, 100);
            friendshipSpeed = decimal(values, "friendshipSpeed", friendshipSpeed);
            // Записываем полный список, чтобы было что редактировать.
            values.setProperty("companionLimit", String.valueOf(companionLimit));
            values.setProperty("damageMultiplier", String.valueOf(damageMultiplier));
            values.setProperty("chatterMinutes", String.valueOf(chatterMinutes));
            values.setProperty("giftMinutes", String.valueOf(giftMinutes));
            values.setProperty("wildPigsFaint", String.valueOf(wildPigsFaint));
            values.setProperty("wildWakeSeconds", String.valueOf(wildWakeSeconds));
            values.setProperty("defendRadius", String.valueOf(defendRadius));
            values.setProperty("restDays", String.valueOf(restDays));
            values.setProperty("friendshipSpeed", String.valueOf(friendshipSpeed));
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                values.store(writer, "Super Pigs. 0 in chatterMinutes or giftMinutes turns the feature off");
            }
        } catch (IOException | IllegalArgumentException e) {
            LOG.warn("Super Pigs: не удалось прочитать {}", file, e);
        }
    }

    private static int number(Properties values, String key, int fallback, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(values.getProperty(key, "" + fallback).trim())));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static double decimal(Properties values, String key, double fallback) {
        try {
            double value = Double.parseDouble(values.getProperty(key, "" + fallback).trim().replace(',', '.'));
            return value >= 0 && value <= 20 ? value : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
