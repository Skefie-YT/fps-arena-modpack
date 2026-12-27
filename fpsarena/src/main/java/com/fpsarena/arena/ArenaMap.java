package com.fpsarena.arena;

import com.fpsarena.FpsArena;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ArenaMap {
    public record SpawnPoint(double x, double y, double z, float yaw) {
        public Vec3 vec() {
            return new Vec3(x, y, z);
        }
    }

    public record DomZone(String label, double x, double y, double z, double radius) {
        public Vec3 vec() {
            return new Vec3(x, y, z);
        }
    }

    public final String id;
    public final String displayName;
    public final ResourceKey<Level> dimension;
    public final SpawnPoint redSpawn;
    public final SpawnPoint blueSpawn;
    public final List<SpawnPoint> ffaSpawns;
    public final List<DomZone> domZones;
    public final double voidY;

    public ArenaMap(String id, String displayName, SpawnPoint redSpawn, SpawnPoint blueSpawn,
                    List<SpawnPoint> ffaSpawns, List<DomZone> domZones, double voidY) {
        this.id = id;
        this.displayName = displayName;
        this.dimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(FpsArena.MODID, id));
        this.redSpawn = redSpawn;
        this.blueSpawn = blueSpawn;
        this.ffaSpawns = ffaSpawns;
        this.domZones = domZones;
        this.voidY = voidY;
    }

    public ServerLevel level(MinecraftServer server) {
        ServerLevel lvl = server.getLevel(dimension);
        return lvl != null ? lvl : server.overworld();
    }

    private static final Map<String, ArenaMap> MAPS = new LinkedHashMap<>();

    static {
        register(new ArenaMap(
                "cirrus_park", "Cirrus Park",
                new SpawnPoint(0.5, 6.0, 61.5, 180f),
                new SpawnPoint(0.5, 6.0, -60.5, 0f),
                List.of(
                        new SpawnPoint(0.5, 6.0, 61.5, 180f),
                        new SpawnPoint(0.5, 6.0, -60.5, 0f),
                        new SpawnPoint(25.5, 6.0, 0.5, 90f),
                        new SpawnPoint(-24.5, 6.0, 0.5, -90f)
                ),
                List.of(
                        new DomZone("A", 0.5, 6.0, 35.0, 4.5),
                        new DomZone("B", 0.5, 6.0, 0.5, 5.0),
                        new DomZone("C", 0.5, 6.0, -35.0, 4.5)
                ),
                -10.0
        ));

        register(new ArenaMap(
                "militia", "Militia",
                new SpawnPoint(277.5, -18.0, 43.5, 0f),
                new SpawnPoint(185.5, -18.0, 91.5, 180f),
                List.of(
                        new SpawnPoint(277.5, -18.0, 43.5, 0f),
                        new SpawnPoint(185.5, -18.0, 91.5, 180f),
                        new SpawnPoint(231.5, -18.0, 67.5, 90f),
                        new SpawnPoint(250.0, -18.0, 85.0, -135f)
                ),
                List.of(
                        new DomZone("A", 268.0, -18.0, 50.0, 4.0),
                        new DomZone("B", 231.5, -18.0, 67.5, 4.5),
                        new DomZone("C", 195.0, -18.0, 85.0, 4.0)
                ),
                -62.0
        ));

        register(new ArenaMap(
                "st_marc", "St. Marc",
                new SpawnPoint(-0.5, -60.0, 50.5, 90f),
                new SpawnPoint(-37.5, -60.0, 135.5, 180f),
                List.of(
                        new SpawnPoint(-0.5, -60.0, 50.5, 90f),
                        new SpawnPoint(-37.5, -60.0, 135.5, 180f),
                        new SpawnPoint(-18.5, -60.0, 92.5, 0f),
                        new SpawnPoint(-28.5, -60.0, 70.5, -90f)
                ),
                List.of(
                        new DomZone("A", -7.5, -60.0, 55.0, 4.0),
                        new DomZone("B", -19.0, -60.0, 93.0, 4.5),
                        new DomZone("C", -35.0, -60.0, 128.0, 4.0)
                ),
                -62.0
        ));

        register(new ArenaMap(
                "trial_chambers", "Trial Chambers",
                new SpawnPoint(-30.5, -16.0, -161.5, 0f),
                new SpawnPoint(-30.5, -16.0, -101.5, 180f),
                List.of(
                        new SpawnPoint(-30.5, -16.0, -161.5, 0f),
                        new SpawnPoint(-30.5, -16.0, -101.5, 180f),
                        new SpawnPoint(-12.5, -16.0, -131.5, 90f),
                        new SpawnPoint(-48.5, -16.0, -131.5, -90f)
                ),
                List.of(
                        new DomZone("A", -30.5, -16.0, -148.0, 4.0),
                        new DomZone("B", -30.5, -16.0, -131.5, 4.5),
                        new DomZone("C", -30.5, -16.0, -115.0, 4.0)
                ),
                -40.0
        ));
    }

    private static void register(ArenaMap map) {
        MAPS.put(map.id, map);
    }

    public static List<ArenaMap> all() {
        return List.copyOf(MAPS.values());
    }

    public static ArenaMap get(String id) {
        return MAPS.getOrDefault(id.toLowerCase(), MAPS.get("cirrus_park"));
    }
}
