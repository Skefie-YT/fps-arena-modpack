package com.fpsarena.bot;

import com.fpsarena.arena.ArenaMap;
import com.fpsarena.game.GameMode;
import com.fpsarena.game.MatchManager;
import com.fpsarena.tacz.TaczHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public final class BotManager {
    public enum Difficulty {
        EASY(0.45f, 3.0f, 18),
        NORMAL(0.70f, 4.5f, 12),
        HARD(0.90f, 6.0f, 8);

        public final float accuracy;
        public final float damage;
        public final int fireIntervalTicks;

        Difficulty(float accuracy, float damage, int fireIntervalTicks) {
            this.accuracy = accuracy;
            this.damage = damage;
            this.fireIntervalTicks = fireIntervalTicks;
        }
    }

    public static class BotData {
        public final UUID entityId;
        public final String name;
        public boolean redTeam;
        public Difficulty difficulty;
        public int cooldown;
        public int gunGameTier = 0;

        public BotData(UUID entityId, String name, boolean redTeam, Difficulty difficulty) {
            this.entityId = entityId;
            this.name = name;
            this.redTeam = redTeam;
            this.difficulty = difficulty;
        }
    }

    private static final List<String> NAMES = List.of(
            "Ghost", "Price", "Soap", "Gaz", "Roach", "Mason", "Woods", "Hudson", "Makarov", "Reznov", "Kamarov", "Nikolai"
    );
    private static final Map<UUID, BotData> BOTS = new LinkedHashMap<>();
    private static final Random RNG = new Random();

    public static Collection<BotData> all() {
        return BOTS.values();
    }

    public static boolean isBot(LivingEntity entity) {
        return entity != null && BOTS.containsKey(entity.getUUID());
    }

    public static BotData get(UUID id) {
        return BOTS.get(id);
    }

    public static void clear(MinecraftServer server) {
        for (ServerLevel lvl : server.getAllLevels()) {
            for (UUID id : List.copyOf(BOTS.keySet())) {
                var e = lvl.getEntity(id);
                if (e != null) e.discard();
            }
        }
        BOTS.clear();
    }

    public static void spawnBots(MinecraftServer server, ArenaMap map, GameMode mode, int count, Difficulty diff) {
        ServerLevel lvl = map.level(server);
        for (int i = 0; i < count; i++) {
            boolean red = (i % 2 == 0);
            ArenaMap.SpawnPoint sp = mode.teamBased
                    ? (red ? map.redSpawn : map.blueSpawn)
                    : map.ffaSpawns.get(i % map.ffaSpawns.size());

            Skeleton bot = new Skeleton(EntityType.SKELETON, lvl);
            bot.setPos(sp.x() + (RNG.nextDouble() - 0.5) * 2.0, sp.y(), sp.z() + (RNG.nextDouble() - 0.5) * 2.0);
            bot.setPersistenceRequired();
            bot.getTags().add("fpsarena_bot");

            String botName = "[BOT] " + NAMES.get(BOTS.size() % NAMES.size());
            ChatFormatting color = mode.teamBased ? (red ? ChatFormatting.RED : ChatFormatting.BLUE) : ChatFormatting.YELLOW;
            bot.setCustomName(Component.literal(botName).withStyle(color));
            bot.setCustomNameVisible(true);

            // Equip tactical armor & TaCZ gun
            bot.setItemSlot(EquipmentSlot.HEAD, new ItemStack(mode.teamBased ? (red ? Items.RED_WOOL : Items.BLUE_WOOL) : Items.IRON_HELMET));
            bot.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            bot.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            bot.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
            bot.setItemSlot(EquipmentSlot.MAINHAND, TaczHelper.createGun(red ? "tacz:ak47" : "tacz:m4a1", 30));
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                bot.setDropChance(slot, 0.0f);
            }

            if (bot.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
                bot.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.28);
            }
            if (bot.getAttribute(Attributes.FOLLOW_RANGE) != null) {
                bot.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(64.0);
            }

            // Clear default skeleton bow AI so we control movement & gunshots
            bot.goalSelector.removeAllGoals(g -> true);
            bot.targetSelector.removeAllGoals(g -> true);

            lvl.addFreshEntity(bot);
            BOTS.put(bot.getUUID(), new BotData(bot.getUUID(), botName, red, diff));
        }
    }

    public static void tick(MinecraftServer server, MatchManager mm) {
        if (BOTS.isEmpty()) return;
        ArenaMap map = mm.currentMap();
        GameMode mode = mm.currentMode();
        ServerLevel lvl = map.level(server);

        Iterator<Map.Entry<UUID, BotData>> it = BOTS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, BotData> entry = it.next();
            BotData data = entry.getValue();
            var raw = lvl.getEntity(data.entityId);
            if (!(raw instanceof Mob bot) || !bot.isAlive()) {
                it.remove();
                continue;
            }
            // Void respawn
            if (bot.getY() < map.voidY) {
                ArenaMap.SpawnPoint sp = mode.teamBased ? (data.redTeam ? map.redSpawn : map.blueSpawn)
                        : map.ffaSpawns.get(RNG.nextInt(map.ffaSpawns.size()));
                bot.teleportTo(sp.x(), sp.y(), sp.z());
            }

            LivingEntity target = findTarget(lvl, bot, data, mode, mm);
            if (target != null) {
                bot.getLookControl().setLookAt(target, 30f, 30f);
                double dist = bot.distanceTo(target);
                if (dist > 14.0) {
                    bot.getNavigation().moveTo(target, 1.15);
                } else if (dist < 5.0) {
                    bot.getNavigation().stop();
                }

                if (data.cooldown > 0) {
                    data.cooldown--;
                } else if (hasLineOfSight(lvl, bot, target)) {
                    fireAt(lvl, bot, target, data);
                    data.cooldown = data.difficulty.fireIntervalTicks;
                }
            } else if (mode == GameMode.DOMINATION && !map.domZones.isEmpty()) {
                ArenaMap.DomZone z = map.domZones.get(Math.abs(bot.getId()) % map.domZones.size());
                bot.getNavigation().moveTo(z.x(), z.y(), z.z(), 1.1);
            }
        }
    }

    private static LivingEntity findTarget(ServerLevel lvl, Mob bot, BotData data, GameMode mode, MatchManager mm) {
        LivingEntity best = null;
        double bestDist = 48.0 * 48.0;

        for (ServerPlayer p : lvl.players()) {
            if (!p.isAlive() || p.isSpectator() || p.isCreative()) continue;
            if (mode.teamBased && mm.isRed(p.getUUID()) == data.redTeam) continue;
            double d = bot.distanceToSqr(p);
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        for (BotData other : BOTS.values()) {
            if (other.entityId.equals(data.entityId)) continue;
            if (mode.teamBased && other.redTeam == data.redTeam) continue;
            var e = lvl.getEntity(other.entityId);
            if (e instanceof LivingEntity le && le.isAlive()) {
                double d = bot.distanceToSqr(le);
                if (d < bestDist) {
                    bestDist = d;
                    best = le;
                }
            }
        }
        return best;
    }

    private static boolean hasLineOfSight(ServerLevel lvl, LivingEntity from, LivingEntity to) {
        Vec3 start = from.getEyePosition();
        Vec3 end = to.getEyePosition();
        HitResult hit = lvl.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from));
        return hit.getType() == HitResult.Type.MISS;
    }

    private static void fireAt(ServerLevel lvl, Mob bot, LivingEntity target, BotData data) {
        lvl.playSound(null, bot.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 0.7f, 1.8f);
        Vec3 from = bot.getEyePosition();
        Vec3 to = target.getEyePosition();
        Vec3 dir = to.subtract(from).normalize();
        for (int i = 1; i <= 5; i++) {
            Vec3 pt = from.add(dir.scale(i * 2.5));
            lvl.sendParticles(ParticleTypes.SMOKE, pt.x, pt.y, pt.z, 1, 0, 0, 0, 0);
        }
        if (RNG.nextFloat() <= data.difficulty.accuracy) {
            target.hurt(lvl.damageSources().mobAttack(bot), data.difficulty.damage);
        }
    }
}
