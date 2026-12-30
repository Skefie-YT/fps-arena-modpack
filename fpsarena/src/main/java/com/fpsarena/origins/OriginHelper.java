package com.fpsarena.origins;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.fml.ModList;

import java.util.*;

/**
 * Integrates NeoOrigins (mod id: neoorigins) with FPS Arena:
 * - Curates 31 FPS-ready Origins (excluding dry-land suffocating & daylight-burning origins)
 * - Rolls a random Origin (never repeating the same one back-to-back)
 * - Used on join, match start, /roll, and on every Gun Game weapon level-up.
 */
public final class OriginHelper {
    public record OriginEntry(String id, String displayName, String summary) {}

    public static final List<OriginEntry> POOL = List.of(
            new OriginEntry("neoorigins:avian", "Avian", "Swift & slow-falling featherweight"),
            new OriginEntry("neoorigins:blazeling", "Blazeling", "Fire-immune brawler with blazing power"),
            new OriginEntry("neoorigins:elytrian", "Elytrian", "Built-in wings & high-flying launch"),
            new OriginEntry("neoorigins:enderian", "Enderian", "Built-in ender pearl teleport & reach"),
            new OriginEntry("neoorigins:arachnid", "Arachnid", "Wall-climbing & web-flinging hunter"),
            new OriginEntry("neoorigins:shulk", "Shulk", "Natural armor shell & heavy defense"),
            new OriginEntry("neoorigins:feline", "Feline", "High sprint jump, pounce & no fall damage"),
            new OriginEntry("neoorigins:golem", "Golem", "Heavy iron tank with massive knockback resist"),
            new OriginEntry("neoorigins:sylvan", "Sylvan", "Forest spirit with agility & nature powers"),
            new OriginEntry("neoorigins:draconic", "Draconic", "Fire-immune dragon blood & fierce abilities"),
            new OriginEntry("neoorigins:tiny", "Tiny", "Small hitbox, quick & wall-climbing"),
            new OriginEntry("neoorigins:voidwalker", "Voidwalker", "Short-range blink & phase-shifting"),
            new OriginEntry("neoorigins:stoneguard", "Stoneguard", "Living stone armor & thorns defense"),
            new OriginEntry("neoorigins:inchling", "Inchling", "Tiny quarter-size hitbox & rapid climbing"),
            new OriginEntry("neoorigins:frostborn", "Frostborn", "Ice elemental that chills enemies"),
            new OriginEntry("neoorigins:hiveling", "Hiveling", "Free-flying insectoid with venomous strikes"),
            new OriginEntry("neoorigins:cinderborn", "Cinderborn", "Volcanic fire elemental immune to flame"),
            new OriginEntry("neoorigins:gorgon", "Gorgon", "Petrifying gaze & stone-hard toughness"),
            new OriginEntry("neoorigins:automaton", "Automaton", "Armored mechanical construct"),
            new OriginEntry("neoorigins:dwarf", "Dwarf", "Compact, sturdy underground fighter"),
            new OriginEntry("neoorigins:breeze", "Breeze", "Airborne Trial Chamber wind-dasher"),
            new OriginEntry("neoorigins:earth_mage", "Earth Mage", "Ground-slamming geomancer & stone walls"),
            new OriginEntry("neoorigins:fire_mage", "Fire Mage", "Pyromancer with fireballs & flame bursts"),
            new OriginEntry("neoorigins:air_mage", "Air Mage", "Aeromancer with wind charges & updrafts"),
            new OriginEntry("neoorigins:gravity_mage", "Gravity Mage", "Space-warping singularity & gravity pulls"),
            new OriginEntry("neoorigins:asura", "Asura", "Berserker who grows stronger at low HP"),
            new OriginEntry("neoorigins:windwalker", "Windwalker", "Air-stepping, wall-running gale dasher"),
            new OriginEntry("neoorigins:qi_cultivator", "Qi Cultivator", "Ranged Qi palm-strikes & hardened flesh"),
            new OriginEntry("neoorigins:golden_body", "Golden Body", "Unshakeable armored wall with thorns"),
            new OriginEntry("neoorigins:iron_monk", "Iron Monk", "Stamina-guarding martial arts defender"),
            new OriginEntry("neoorigins:sword_immortal", "Sword Immortal", "Blade-flying & blinking sword-qi master")
    );

    private static final Random RNG = new Random();
    private static final Map<UUID, OriginEntry> CURRENT = new HashMap<>();
    private static final Map<UUID, Long> LAST_MANUAL_ROLL_MS = new HashMap<>();
    private static final long MANUAL_ROLL_COOLDOWN_MS = 20_000L;

    private OriginHelper() {}

    public static boolean isAvailable() {
        return ModList.get().isLoaded("neoorigins");
    }

    public static OriginEntry getCurrent(UUID playerId) {
        return CURRENT.get(playerId);
    }

    public static String getCurrentName(UUID playerId) {
        OriginEntry e = CURRENT.get(playerId);
        return e != null ? e.displayName() : "None";
    }

    public static void clearPlayer(UUID playerId) {
        CURRENT.remove(playerId);
        LAST_MANUAL_ROLL_MS.remove(playerId);
    }

    public static boolean hasOrigin(UUID playerId) {
        return CURRENT.containsKey(playerId);
    }

    /**
     * Rolls and applies a new random Origin to the player.
     * Guaranteed not to repeat the player's immediately previous Origin.
     */
    public static OriginEntry rollRandomOrigin(ServerPlayer player, String prefix, boolean playSound) {
        if (!isAvailable() || player == null || player.server == null) {
            return null;
        }
        OriginEntry prev = CURRENT.get(player.getUUID());
        OriginEntry picked;
        if (POOL.size() > 1 && prev != null) {
            do {
                picked = POOL.get(RNG.nextInt(POOL.size()));
            } while (picked.id().equals(prev.id()));
        } else {
            picked = POOL.get(RNG.nextInt(POOL.size()));
        }

        applyOrigin(player, picked);
        CURRENT.put(player.getUUID(), picked);

        player.sendSystemMessage(
                Component.literal("★ " + prefix + ": ").withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)
                        .append(Component.literal(picked.displayName()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                        .append(Component.literal(" — " + picked.summary()).withStyle(ChatFormatting.GRAY))
        );

        if (playSound) {
            player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9f, 1.2f);
        }
        return picked;
    }

    /**
     * Manual /roll command with cooldown check (when inside an active match).
     */
    public static boolean tryManualRoll(ServerPlayer player, boolean enforceCooldown) {
        if (!isAvailable()) {
            player.sendSystemMessage(Component.literal("Origins mod is not loaded on this server.").withStyle(ChatFormatting.RED));
            return false;
        }
        long now = System.currentTimeMillis();
        if (enforceCooldown) {
            long last = LAST_MANUAL_ROLL_MS.getOrDefault(player.getUUID(), 0L);
            long remaining = MANUAL_ROLL_COOLDOWN_MS - (now - last);
            if (remaining > 0) {
                long sec = (remaining + 999) / 1000;
                player.sendSystemMessage(Component.literal("Wait " + sec + "s before rolling another Origin!").withStyle(ChatFormatting.RED));
                return false;
            }
            LAST_MANUAL_ROLL_MS.put(player.getUUID(), now);
        }
        rollRandomOrigin(player, "Origin Rolled", true);
        return true;
    }

    private static void applyOrigin(ServerPlayer player, OriginEntry entry) {
        MinecraftServer server = player.server;
        String cmd = "origin set " + player.getScoreboardName() + " neoorigins:origin " + entry.id();
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput().withPermission(4),
                cmd
        );
        // Clamp health cleanly if the new Origin has a lower max health
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }
}
