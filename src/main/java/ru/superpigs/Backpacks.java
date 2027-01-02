package ru.superpigs;

import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Содержимое рюкзаков в данных мира. На свинье лежит только метка (сундук в слоте тела),
 * чтобы клиент нарисовал сумки. Сами вещи не копируются и не теряются при выгрузке.
 */
public final class Backpacks extends SavedData {
    private static final int SIZE = 27;
    private final Map<UUID, Bag> bags = new HashMap<>();

    /** Открытое окно и сохранение работают с одним и тем же объектом, поэтому копий вещей не бывает. */
    private final class Bag extends SimpleContainer {
        private Pig pig;

        Bag() {
            super(SIZE);
        }

        @Override
        public void setChanged() {
            super.setChanged();
            Backpacks.this.setDirty();
        }

        @Override
        public boolean stillValid(Player player) {
            return pig != null && pig.isAlive() && player.distanceToSqr(pig) <= 64.0;
        }
    }

    public Backpacks() {}

    private Backpacks(Map<String, List<ItemStack>> loaded) {
        loaded.forEach((id, items) -> {
            Bag bag = new Bag();
            for (int i = 0; i < Math.min(items.size(), SIZE); i++) bag.setItem(i, items.get(i));
            bags.put(UUID.fromString(id), bag);
        });
    }

    private Map<String, List<ItemStack>> encode() {
        Map<String, List<ItemStack>> result = new HashMap<>();
        bags.forEach((id, bag) -> {
            List<ItemStack> items = new ArrayList<>(SIZE);
            for (int i = 0; i < SIZE; i++) items.add(bag.getItem(i));
            result.put(id.toString(), items);
        });
        return result;
    }

    private static final Codec<Backpacks> CODEC = Codec
            .unboundedMap(Codec.STRING, ItemStack.OPTIONAL_CODEC.listOf())
            .xmap(Backpacks::new, Backpacks::encode);

    private static final SavedDataType<Backpacks> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(SuperPigs.MOD_ID, "backpacks"), Backpacks::new, CODEC, null);

    private static Backpacks get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    @SuppressWarnings("unchecked")
    public static void open(ServerPlayer player, Pig pig) {
        Backpacks data = get(player.level().getServer());
        Bag bag = data.bags.computeIfAbsent(pig.getUUID(), id -> data.new Bag());
        bag.pig = pig;
        int rows = Friendship.bagRows(pig);
        MenuType<ChestMenu> type = (MenuType<ChestMenu>) BuiltInRegistries.MENU.getValue(
                Identifier.fromNamespaceAndPath("minecraft", "generic_9x" + rows));
        player.openMenu(new SimpleMenuProvider(
                (containerId, inventory, viewer) -> new ChestMenu(type, containerId, inventory, bag, rows),
                Component.literal("Рюкзак: " + PigTraits.name(pig))));
    }

    /** Высыпает вещи на землю: свинья отпущена или перестала быть компаньоном. */
    public static void spill(ServerLevel level, UUID pig, double x, double y, double z) {
        Backpacks data = get(level.getServer());
        Bag bag = data.bags.remove(pig);
        if (bag == null) return;
        for (int i = 0; i < SIZE; i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty()) continue;
            level.addFreshEntity(new ItemEntity(level, x, y + 0.5, z, stack.copy()));
            bag.setItem(i, ItemStack.EMPTY);
        }
        bag.pig = null;
        data.setDirty();
    }

    /** Есть ли на свинье метка рюкзака. Работает и на клиенте. */
    public static boolean marked(Pig pig) {
        return pig.getItemBySlot(EquipmentSlot.BODY).getItem().getDescriptionId().equals("block.minecraft.chest");
    }

    public static void mark(Pig pig, boolean companion) {
        if (companion && pig.getItemBySlot(EquipmentSlot.BODY).isEmpty()) {
            pig.setItemSlot(EquipmentSlot.BODY, new ItemStack(Items.CHEST));
            pig.setDropChance(EquipmentSlot.BODY, 0.0F);
        } else if (!companion && marked(pig)) {
            pig.setItemSlot(EquipmentSlot.BODY, ItemStack.EMPTY);
        }
    }
}
