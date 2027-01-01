package ru.superpigs;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/** Сервер -> клиент: что показать в окне. open=false только обновляет уже открытое окно. */
public record OpenDialoguePayload(boolean open, int entityId, String name, String personality,
                                  String line, List<Option> options) implements CustomPacketPayload {
    public record Option(String label, String command) {}

    public static final CustomPacketPayload.Type<OpenDialoguePayload> TYPE = new CustomPacketPayload.Type<>(
            Identifier.fromNamespaceAndPath(SuperPigs.MOD_ID, "dialogue"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenDialoguePayload> CODEC =
            StreamCodec.of(OpenDialoguePayload::write, OpenDialoguePayload::read);

    private static void write(RegistryFriendlyByteBuf buf, OpenDialoguePayload payload) {
        buf.writeBoolean(payload.open);
        buf.writeVarInt(payload.entityId);
        buf.writeUtf(payload.name);
        buf.writeUtf(payload.personality);
        buf.writeUtf(payload.line);
        buf.writeVarInt(payload.options.size());
        for (Option option : payload.options) {
            buf.writeUtf(option.label);
            buf.writeUtf(option.command);
        }
    }

    private static OpenDialoguePayload read(RegistryFriendlyByteBuf buf) {
        boolean open = buf.readBoolean();
        int entityId = buf.readVarInt();
        String name = buf.readUtf();
        String personality = buf.readUtf();
        String line = buf.readUtf();
        int count = buf.readVarInt();
        List<Option> options = new ArrayList<>();
        for (int i = 0; i < count; i++) options.add(new Option(buf.readUtf(), buf.readUtf()));
        return new OpenDialoguePayload(open, entityId, name, personality, line, options);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
