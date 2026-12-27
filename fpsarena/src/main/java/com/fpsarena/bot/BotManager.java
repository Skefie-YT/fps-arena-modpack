package com.fpsarena.bot;

import com.fpsarena.arena.ArenaMap;
import com.fpsarena.game.GameMode;
import com.fpsarena.game.MatchManager;
import com.fpsarena.tacz.TaczHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class BotManager {
    public static final String BOT_TAG = "fpsarena_bot";

    public enum Difficulty {
        EASY(0.45f, 2.0f, 16),
        NORMAL(0.62f, 3.0f, 12),
        HARD(0.82f, 4.5f, 8);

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
        public final boolean goldTeam;
        public final Difficulty difficulty;
        public int cooldown;
        public int gunGameTier = 0;

        public BotData(UUID entityId, String name, boolean goldTeam, Difficulty difficulty) {
            this.entityId = entityId;
            this.name = name;
            this.goldTeam = goldTeam;
            this.difficulty = difficulty;
        }
    }

    private static final List<String> NAMES = List.of(
            "Ghost", "Price", "Soap", "Gaz", "Roach", "Mason", "Woods", "Hudson", "Makarov", "Reznov", "Kamarov", "Nikolai"
    );
    private static final Map<UUID, BotData> BOTS = new ConcurrentHashMap<>();
    private static final AtomicInteger NAME_SEQ = new AtomicInteger(0);
    private static final Random RNG = new Random();

    public static Collection<BotData> all() {
        return BOTS.values();
    }

    public static boolean isTrackedBot(UUID id) {
        return id != null && BOTS.containsKey(id);
    }

    public static boolean isBot(Entity entity) {
        return entity != null && (BOTS.containsKey(entity.getUUID()) || entity.getTags().contains(BOT_TAG));
    }

    public static BotData get(UUID id) {
        return id == null ? null : BOTS.get(id);
    }

    public static BotData remove(UUID id) {
        return id == null ? null : BOTS.remove(id);
    }

    public static void clear(MinecraftServer server) {
        for (ServerLevel lvl : server.getAllLevels()) {
            List<Entity> toDiscard = new ArrayList<>();
            for (Entity e : lvl.getAllEntities()) {
                if (BOTS.containsKey(e.getUUID()) || e.getTags().contains(BOT_TAG)) {
                    toDiscard.add(e);
                }
            }
            for (Entity e : toDiscard) {
                e.discard();
            }
        }
        BOTS.clear();
    }

    public static void spawnBots(MinecraftServer server, ArenaMap map, GameMode mode, int count, Difficulty diff) {
        for (int i = 0; i < count; i++) {
            spawnSingleBot(server, map, mode, i % 2 == 0, diff);
        }
    }

    public static void spawnSingleBot(MinecraftServer server, ArenaMap map, GameMode mode, boolean goldTeam, Difficulty diff) {
        ServerLevel lvl = map.level(server);
        ArenaMap.SpawnPoint sp = mode.teamBased
                ? (goldTeam ? map.redSpawn : map.blueSpawn)
                : pickFarthestFfaSpawn(lvl, map.ffaSpawns);

        double sx = sp.x() + (RNG.nextDouble() - 0.5) * 1.5;
        double sz = sp.z() + (RNG.nextDouble() - 0.5) * 1.5;
        double sy = findSafeY(lvl, sx, sp.y(), sz);

        Skeleton bot = new Skeleton(EntityType.SKELETON, lvl);
        bot.setPos(sx, sy, sz);
        if (!lvl.noCollision(bot)) {
            bot.setPos(sp.x(), sp.y(), sp.z());
        }
        bot.setYRot(sp.yaw());
        bot.addTag(BOT_TAG);
        bot.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 0, false, false));

        String baseName = NAMES.get(Math.floorMod(NAME_SEQ.getAndIncrement(), NAMES.size()));
        String botName = (mode.teamBased ? (goldTeam ? "[GOLD] " : "[RED] ") : "[BOT] ") + baseName;
        ChatFormatting color = mode.teamBased ? (goldTeam ? ChatFormatting.GOLD : ChatFormatting.RED) : ChatFormatting.YELLOW;
        bot.setCustomName(Component.literal(botName).withStyle(color));
        bot.setCustomNameVisible(true);

        // Unbreakable team helmet so bots never burn or lose team color
        ItemStack helm = new ItemStack(mode.teamBased ? (goldTeam ? Items.GOLDEN_HELMET : Items.RED_WOOL) : Items.IRON_HELMET);
        helm.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
        bot.setItemSlot(EquipmentSlot.HEAD, helm);
        if (mode.teamBased && goldTeam) {
            ItemStack chest = new ItemStack(Items.GOLDEN_CHESTPLATE);
            chest.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
            bot.setItemSlot(EquipmentSlot.CHEST, chest);
        }
        bot.setItemSlot(EquipmentSlot.MAINHAND, TaczHelper.createGun(goldTeam ? "tacz:m4a1" : "tacz:ak47", 30));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            bot.setDropChance(slot, 0.0f);
        }

        if (bot.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
            bot.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.30);
        }
        if (bot.getAttribute(Attributes.FOLLOW_RANGE) != null) {
            bot.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(80.0);
        }

        bot.goalSelector.removeAllGoals(g -> true);
        bot.targetSelector.removeAllGoals(g -> true);

        // Register in BOTS *before* addFreshEntity so EntityJoinLevelEvent recognizes it as live
        BOTS.put(bot.getUUID(), new BotData(bot.getUUID(), botName, goldTeam, diff));
        if (!lvl.addFreshEntity(bot)) {
            BOTS.remove(bot.getUUID());
        }
    }

    public static void tick(MinecraftServer server, MatchManager mm) {
        if (BOTS.isEmpty()) return;
        ArenaMap map = mm.currentMap();
        GameMode mode = mm.currentMode();
        ServerLevel lvl = map.level(server);

        for (BotData data : List.copyOf(BOTS.values())) {
            Entity raw = lvl.getEntity(data.entityId);
            if (!(raw instanceof Mob bot) || !bot.isAlive()) {
                BOTS.remove(data.entityId);
                continue;
            }
            if (bot.isOnFire()) {
                bot.clearFire();
            }
            if (bot.getY() < map.voidY) {
                ArenaMap.SpawnPoint sp = mode.teamBased ? (data.goldTeam ? map.redSpawn : map.blueSpawn)
                        : pickFarthestFfaSpawn(lvl, map.ffaSpawns);
                bot.teleportTo(sp.x(), sp.y(), sp.z());
            }

            bot.setTarget(null);
            LivingEntity target = findTarget(lvl, bot, data, mode, mm);
            if (target != null) {
                bot.getLookControl().setLookAt(target, 45f, 45f);
                double dist = bot.distanceTo(target);
                boolean los = hasLineOfSight(lvl, bot, target);
                if (!los || dist > 16.0) {
                    bot.getNavigation().moveTo(target, 1.25);
                } else {
                    bot.getNavigation().stop();
                    float strafeDir = ((bot.tickCount / 20 + bot.getId()) % 2 == 0) ? 0.6f : -0.6f;
                    bot.getMoveControl().strafe(dist < 6.0 ? -0.4f : 0.2f, strafeDir);
                }

                if (data.cooldown > 0) {
                    data.cooldown--;
                } else if (los) {
                    fireAt(lvl, bot, target, data, mm);
                    data.cooldown = data.difficulty.fireIntervalTicks;
                }
            } else {
                if (mode == GameMode.DOMINATION && !map.domZones.isEmpty()) {
                    ArenaMap.DomZone z = map.domZones.get(Math.abs(bot.getId() + bot.tickCount / 100) % map.domZones.size());
                    bot.getNavigation().moveTo(z.x(), z.y(), z.z(), 1.2);
                } else {
                    ArenaMap.SpawnPoint opp = mode.teamBased ? (data.goldTeam ? map.blueSpawn : map.redSpawn)
                            : map.ffaSpawns.get(Math.abs(bot.getId()) % map.ffaSpawns.size());
                    bot.getNavigation().moveTo(opp.x(), opp.y(), opp.z(), 1.2);
                }
            }
        }
    }

    private static LivingEntity findTarget(ServerLevel lvl, Mob bot, BotData data, GameMode mode, MatchManager mm) {
        LivingEntity best = null;
        double bestDist = 72.0 * 72.0;

        for (ServerPlayer p : lvl.players()) {
            if (!p.isAlive() || p.isSpectator() || p.isCreative()) continue;
            if (mm.isTeammate(bot.getUUID(), p.getUUID())) continue;
            double d = bot.distanceToSqr(p);
            if (d < bestDist) {
                bestDist = d;
                best = p;
            }
        }
        for (BotData other : BOTS.values()) {
            if (other.entityId.equals(data.entityId)) continue;
            if (mm.isTeammate(bot.getUUID(), other.entityId)) continue;
            Entity e = lvl.getEntity(other.entityId);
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

    private static void fireAt(ServerLevel lvl, Mob bot, LivingEntity target, BotData data, MatchManager mm) {
        if (!target.isAlive() || target.isDeadOrDying()) return;
        if (mm.isTeammate(bot.getUUID(), target.getUUID())) return;
        lvl.playSound(null, bot.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 0.7f, 1.8f);
        Vec3 from = bot.getEyePosition();
        Vec3 to = target.getEyePosition();
        Vec3 dir = to.subtract(from).normalize();
        for (int i = 1; i <= 5; i++) {
            Vec3 pt = from.add(dir.scale(i * 2.5));
            lvl.sendParticles(ParticleTypes.SMOKE, pt.x, pt.y, pt.z, 1, 0, 0, 0, 0);
        }
        if (RNG.nextFloat() <= data.difficulty.accuracy) {
            target.invulnerableTime = 0;
            target.hurt(lvl.damageSources().mobAttack(bot), data.difficulty.damage);
        }
    }

    private static ArenaMap.SpawnPoint pickFarthestFfaSpawn(ServerLevel lvl, List<ArenaMap.SpawnPoint> spawns) {
        if (lvl.players().isEmpty()) {
            return spawns.get(RNG.nextInt(spawns.size()));
        }
        ArenaMap.SpawnPoint best = spawns.get(0);
        double bestMinDist = -1.0;
        for (ArenaMap.SpawnPoint sp : spawns) {
            double minDist = Double.MAX_VALUE;
            for (ServerPlayer p : lvl.players()) {
                double d = p.position().distanceToSqr(sp.x(), sp.y(), sp.z());
                if (d < minDist) minDist = d;
            }
            if (minDist > bestMinDist) {
                bestMinDist = minDist;
                best = sp;
            }
        }
        return best;
    }

    private static double findSafeY(ServerLevel lvl, double x, double baseY, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int by = (int) Math.floor(baseY);
        for (int dy = 2; dy >= -2; dy--) {
            BlockPos pos = new BlockPos(bx, by + dy, bz);
            if (!lvl.getBlockState(pos.below()).isAir()
                    && lvl.getBlockState(pos).isAir()
                    && lvl.getBlockState(pos.above()).isAir()) {
                return by + dy;
            }
        }
        return baseY;
    }
}
