package com.fpsarena.game;

import com.fpsarena.profile.ProfileManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.*;

public final class KillstreakManager {
    private static final Map<UUID, Integer> STREAKS = new HashMap<>();

    public static void resetAll() {
        STREAKS.clear();
    }

    public static void reset(UUID id) {
        STREAKS.remove(id);
    }

    public static int get(UUID id) {
        return STREAKS.getOrDefault(id, 0);
    }

    public static int onKill(ServerPlayer killer, MinecraftServer server, MatchManager mm) {
        int streak = STREAKS.getOrDefault(killer.getUUID(), 0) + 1;
        STREAKS.put(killer.getUUID(), streak);

        if (streak == 3) {
            triggerUav(killer, server, mm);
        } else if (streak == 5) {
            triggerCarePackage(killer);
        } else if (streak == 7) {
            triggerAirstrike(killer, server, mm);
        } else if (streak == 9) {
            triggerJuggernaut(killer);
        } else if (streak == 12) {
            triggerNuke(killer, server, mm);
        }
        return streak;
    }

    private static void triggerUav(ServerPlayer killer, MinecraftServer server, MatchManager mm) {
        broadcast(server, Component.literal("[STREAK] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
                .append(Component.literal(killer.getScoreboardName() + " called in a UAV! Enemies revealed for 15s.").withStyle(ChatFormatting.YELLOW)));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getUUID().equals(killer.getUUID())) continue;
            if (mm.isTeammate(killer.getUUID(), p.getUUID())) continue;
            ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
            if ("GHOST".equalsIgnoreCase(prof.loadouts.get(prof.activeSlot).perk)) continue;
            p.addEffect(new MobEffectInstance(MobEffects.GLOWING, 15 * 20, 0, false, false));
        }
    }

    private static void triggerCarePackage(ServerPlayer killer) {
        killer.sendSystemMessage(Component.literal("[STREAK] Care Package! +$100 Coins, +2 Golden Apples, & Speed Boost!").withStyle(ChatFormatting.GREEN));
        killer.getInventory().add(new ItemStack(Items.GOLDEN_APPLE, 2));
        killer.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 20 * 20, 1, false, false));
        ProfileManager.PlayerProfile prof = ProfileManager.get(killer.getUUID(), killer.getScoreboardName());
        prof.coins += 100;
        killer.level().playSound(null, killer.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1f, 1.2f);
    }

    private static void triggerAirstrike(ServerPlayer killer, MinecraftServer server, MatchManager mm) {
        broadcast(server, Component.literal("[STREAK] ").withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
                .append(Component.literal(killer.getScoreboardName() + " called in an AIRSTRIKE!").withStyle(ChatFormatting.GOLD)));
        ServerLevel lvl = killer.serverLevel();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getUUID().equals(killer.getUUID()) || mm.isTeammate(killer.getUUID(), p.getUUID())) continue;
            if (p.serverLevel() == lvl && p.isAlive()) {
                lvl.explode(killer, p.getX(), p.getY(), p.getZ(), 2.5f, Level.ExplosionInteraction.NONE);
                break;
            }
        }
    }

    private static void triggerJuggernaut(ServerPlayer killer) {
        killer.sendSystemMessage(Component.literal("[STREAK] JUGGERNAUT SUIT EQUIPPED!").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
        killer.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
        killer.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
        killer.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
        killer.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 45 * 20, 1, false, false));
        killer.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 45 * 20, 3, false, false));
    }

    private static void triggerNuke(ServerPlayer killer, MinecraftServer server, MatchManager mm) {
        broadcast(server, Component.literal("☢ TACTICAL NUKE INCOMING — " + killer.getScoreboardName() + " (12 Killstreak)! ☢")
                .withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD));
        ProfileManager.PlayerProfile prof = ProfileManager.get(killer.getUUID(), killer.getScoreboardName());
        prof.coins += 250;
        ProfileManager.addXp(prof, 500);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.level().playSound(null, p.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.MASTER, 1.5f, 0.6f);
            if (!p.getUUID().equals(killer.getUUID()) && !mm.isTeammate(killer.getUUID(), p.getUUID())) {
                p.hurt(killer.damageSources().playerAttack(killer), 1000f);
            }
        }
    }

    private static void broadcast(MinecraftServer server, Component msg) {
        server.getPlayerList().broadcastSystemMessage(msg, false);
    }
}
