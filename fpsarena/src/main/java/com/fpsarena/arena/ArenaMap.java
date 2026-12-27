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
                "pool_day", "Pool Day",
                new SpawnPoint(-3.5, -59.0, -17.5, 0f),
                new SpawnPoint(-3.5, -59.0, 18.5, 180f),
                List.of(
                        new SpawnPoint(-3.5, -59.0, -17.5, 0f),
                        new SpawnPoint(-3.5, -59.0, 18.5, 180f),
                        new SpawnPoint(12.5, -59.0, 0.5, 90f),
                        new SpawnPoint(-16.5, -59.0, 0.5, -90f)
                ),
                List.of(
                        new DomZone("A", -3.5, -59.0, -12.0, 3.5),
                        new DomZone("B", 0.5, -59.0, 0.5, 4.0),
                        new DomZone("C", -3.5, -59.0, 13.0, 3.5)
                ),
                -69.0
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
                "erratic", "Erratic",
                new SpawnPoint(0.5, 66.0, -53.5, 0f),
                new SpawnPoint(0.5, 66.0, 54.5, 180f),
                List.of(
                        new SpawnPoint(0.5, 66.0, -53.5, 0f),
                        new SpawnPoint(0.5, 66.0, 54.5, 180f),
                        new SpawnPoint(-22.5, 61.0, 0.5, -90f),
                        new SpawnPoint(23.5, 61.0, 0.5, 90f)
                ),
                List.of(
                        new DomZone("A", 0.5, 60.0, -35.5, 4.0),
                        new DomZone("B", 0.5, 60.0, 0.5, 4.5),
                        new DomZone("C", 0.5, 60.0, 36.5, 4.0)
                ),
                50.0
        ));
    }

    private static void register(ArenaMap map) {
        MAPS.put(map.id, map);
    }

    public static List<ArenaMap> all() {
        return List.copyOf(MAPS.values());
    }

    public static ArenaMap get(String id) {
        return MAPS.getOrDefault(id.toLowerCase(), MAPS.get("pool_day"));
    }
}
