package ru.superpigs.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import ru.superpigs.OpenDialoguePayload;

public final class SuperPigsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
            if (entityType.getDescriptionId().equals("entity.minecraft.pig")) {
                helper.register(new HelmetLayer((RenderLayerParent) renderer));
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(OpenDialoguePayload.TYPE, (payload, context) -> {
            Minecraft client = context.client();
            if (client.gui.screen() instanceof PigScreen screen && screen.entityId() == payload.entityId()) {
                screen.update(payload);
            } else if (payload.open()) {
                client.gui.setScreen(new PigScreen(payload));
            }
        });
    }
}
