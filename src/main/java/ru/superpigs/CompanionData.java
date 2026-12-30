package ru.superpigs;

import com.mojang.serialization.Codec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Единственный источник правды о том, кто чей компаньон. Хранится в мире, а не на сущностях,
 * поэтому лимит не зависит от загрузки чанков и от смерти игрока.
 */
public final class CompanionData extends SavedData {
    public static final int LIMIT = 10;

    /** pigUUID -> [ownerUUID, имя] */
    private final Map<String, List<String>> entries;

    public CompanionData() {
        this(Map.of());
    }

    private CompanionData(Map<String, List<String>> loaded) {
        this.entries = new HashMap<>(loaded);
    }

    private static final Codec<CompanionData> CODEC = Codec
            .unboundedMap(Codec.STRING, Codec.STRING.listOf())
            .xmap(CompanionData::new, data -> data.entries);

    private static final SavedDataType<CompanionData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(SuperPigs.MOD_ID, "companions"),
            CompanionData::new, CODEC, null);

    public static CompanionData get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public UUID ownerOf(UUID pig) {
        List<String> entry = entries.get(pig.toString());
        return entry == null ? null : UUID.fromString(entry.get(0));
    }

    /** Отсортировано по UUID, чтобы номера в /superpigs list не менялись случайно. */
    public Map<UUID, String> companionsOf(UUID owner) {
        Map<UUID, String> result = new LinkedHashMap<>();
        entries.entrySet().stream()
                .filter(e -> e.getValue().get(0).equals(owner.toString()))
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> result.put(UUID.fromString(e.getKey()), e.getValue().get(1)));
        return result;
    }

    public List<UUID> allPigs() {
        List<UUID> result = new ArrayList<>(entries.size());
        entries.keySet().forEach(key -> result.add(UUID.fromString(key)));
        return result;
    }

    public boolean add(UUID pig, UUID owner, String name) {
        if (entries.containsKey(pig.toString()) || companionsOf(owner).size() >= LIMIT) return false;
        entries.put(pig.toString(), List.of(owner.toString(), name));
        setDirty();
        return true;
    }

    public void remove(UUID pig) {
        if (entries.remove(pig.toString()) != null) setDirty();
    }
}
