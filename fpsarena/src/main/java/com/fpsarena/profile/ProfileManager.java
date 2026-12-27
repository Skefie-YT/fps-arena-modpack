package com.fpsarena.profile;

import com.fpsarena.FpsArena;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class ProfileManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<UUID, PlayerProfile> PROFILES = new ConcurrentHashMap<>();
    private static Path saveFile;

    public static class LoadoutSlot {
        public String name = "Custom Loadout";
        public String primary = "tacz:m4a1";
        public String secondary = "tacz:glock_17";
        public String optic = "tacz:sight_sro_dot";
        public String muzzle = "tacz:muzzle_brake_pioneer";
        public String perk = "SCAVENGER";
        public String tactical = "FLASHBANG";
    }

    public static class PlayerProfile {
        public String lastName = "Player";
        public int xp = 0;
        public int level = 1;
        public int coins = 250;
        public int kills = 0;
        public int deaths = 0;
        public int assists = 0;
        public int wins = 0;
        public int activeSlot = 0;
        public Set<String> unlocked = new HashSet<>(Set.of(
                "tacz:m4a1", "tacz:ak47", "tacz:hk_mp5a5", "tacz:glock_17", "tacz:cz75",
                "tacz:sight_sro_dot", "tacz:muzzle_brake_pioneer", "SCAVENGER", "FAST_HANDS"
        ));
        public List<LoadoutSlot> loadouts = new ArrayList<>();

        public void ensureLoadouts() {
            while (loadouts.size() < 5) {
                LoadoutSlot s = new LoadoutSlot();
                int idx = loadouts.size();
                if (idx == 0) { s.name = "Assault"; s.primary = "tacz:m4a1"; s.secondary = "tacz:glock_17"; }
                else if (idx == 1) { s.name = "Rusher"; s.primary = "tacz:hk_mp5a5"; s.secondary = "tacz:cz75"; s.perk = "FAST_HANDS"; }
                else if (idx == 2) { s.name = "Heavy"; s.primary = "tacz:ak47"; s.secondary = "tacz:glock_17"; }
                else { s.name = "Loadout " + (idx + 1); }
                loadouts.add(s);
            }
        }

        public String rankTitle() {
            if (level >= 50) return "General";
            if (level >= 40) return "Colonel";
            if (level >= 30) return "Major";
            if (level >= 22) return "Captain";
            if (level >= 15) return "Lieutenant";
            if (level >= 10) return "Sergeant";
            if (level >= 5) return "Corporal";
            return "Private";
        }

        public double kd() {
            return deaths == 0 ? kills : Math.round((kills * 100.0) / deaths) / 100.0;
        }
    }

    public static void load(MinecraftServer server) {
        saveFile = server.getServerDirectory().resolve("config/fpsarena/profiles.json");
        PROFILES.clear();
        if (Files.exists(saveFile)) {
            try {
                String json = Files.readString(saveFile);
                Type t = new TypeToken<Map<UUID, PlayerProfile>>() {}.getType();
                Map<UUID, PlayerProfile> loaded = GSON.fromJson(json, t);
                if (loaded != null) {
                    loaded.forEach((id, p) -> { p.ensureLoadouts(); PROFILES.put(id, p); });
                }
            } catch (Exception e) {
                FpsArena.LOGGER.warn("[FPS Arena] Failed to load profiles: {}", e.toString());
            }
        }
    }

    public static void save() {
        if (saveFile == null) return;
        try {
            Files.createDirectories(saveFile.getParent());
            Files.writeString(saveFile, GSON.toJson(PROFILES));
        } catch (IOException e) {
            FpsArena.LOGGER.warn("[FPS Arena] Failed to save profiles: {}", e.toString());
        }
    }

    public static PlayerProfile get(UUID id, String name) {
        PlayerProfile p = PROFILES.computeIfAbsent(id, k -> {
            PlayerProfile np = new PlayerProfile();
            np.ensureLoadouts();
            return np;
        });
        if (name != null && !name.isBlank()) p.lastName = name;
        return p;
    }

    public static boolean addXp(PlayerProfile p, int amount) {
        p.xp += amount;
        boolean leveled = false;
        while (p.level < 55 && p.xp >= xpForNext(p.level)) {
            p.xp -= xpForNext(p.level);
            p.level++;
            p.coins += 100;
            leveled = true;
        }
        return leveled;
    }

    public static int xpForNext(int level) {
        return 100 + (level - 1) * 50;
    }

    public static List<PlayerProfile> topKills(int limit) {
        return PROFILES.values().stream()
                .sorted(Comparator.comparingInt((PlayerProfile p) -> p.kills).reversed())
                .limit(limit)
                .toList();
    }

    public static List<PlayerProfile> topLevels(int limit) {
        return PROFILES.values().stream()
                .sorted(Comparator.comparingInt((PlayerProfile p) -> p.level).reversed()
                        .thenComparingInt(p -> p.xp).reversed())
                .limit(limit)
                .toList();
    }
}
