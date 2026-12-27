package com.fpsarena.client;

import com.fpsarena.FpsArena;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = FpsArena.MODID, value = Dist.CLIENT)
public final class FpsArenaClient {
    public static final KeyMapping KEY_LOADOUT = new KeyMapping("key.fpsarena.loadout", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_SEMICOLON, "key.categories.fpsarena");
    public static final KeyMapping KEY_VOTE = new KeyMapping("key.fpsarena.vote", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.fpsarena");
    public static final KeyMapping KEY_SHOP = new KeyMapping("key.fpsarena.shop", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.fpsarena");

    @EventBusSubscriber(modid = FpsArena.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent e) {
            e.register(KEY_LOADOUT);
            e.register(KEY_VOTE);
            e.register(KEY_SHOP);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        if (KEY_LOADOUT.consumeClick()) {
            mc.setScreen(new ArenaScreens.LoadoutScreen());
        } else if (KEY_VOTE.consumeClick()) {
            mc.setScreen(new ArenaScreens.VoteScreen());
        } else if (KEY_SHOP.consumeClick()) {
            mc.setScreen(new ArenaScreens.ShopScreen());
        }
    }
}
