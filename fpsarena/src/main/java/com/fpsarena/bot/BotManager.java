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
import net.minecraft.util.Mth;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class BotManager {
    public static final String BOT_TAG = "fpsarena_bot";

    public enum Difficulty {
        EASY(0.062, 2.2f, 14, 14.0f, 11),
        NORMAL(0.036, 3.0f, 9, 20.0f, 8),
        HARD(0.022, 4.0f, 6, 28.0f, 5);

        /** Base angular weapon spread in radians (1-sigma Gaussian cone). */
        public final double baseSpreadRad;
        public final float damage;
        public final int fireIntervalTicks;
        public final float turnRateDegPerTick;
        public final int reactionTicks;

        Difficulty(double baseSpreadRad, float damage, int fireIntervalTicks, float turnRateDegPerTick, int reactionTicks) {
            this.baseSpreadRad = baseSpreadRad;
            this.damage = damage;
            this.fireIntervalTicks = fireIntervalTicks;
            this.turnRateDegPerTick = turnRateDegPerTick;
            this.reactionTicks = reactionTicks;
        }
    }

    public static class BotData {
        public final UUID entityId;
        public final String baseDisplayName;
        public String name;
        public final boolean goldTeam;
        public final Difficulty difficulty;
        public BotOrigin.Profile origin;

        // Combat & gun state
        public int cooldown = 0;
        public int ammoInMag = 24;
        public int reloadTicks = 0;
        public int burstShots = 0;
        public int burstPauseTicks = 0;
        public int abilityCooldown = 40;
        public int gunGameTier = 0;

        // Realistic aim & awareness state
        public UUID targetId = null;
        public Vec3 lastTargetPos = null;
        public int reactionTicks = 0;
        public float aimYaw = 0f;
        public float aimPitch = 0f;
        public boolean aimInitialized = false;
        public UUID recentAttackerId = null;
        public int aggroMemoryTicks = 0;

        // Baritone 3D A* path state
        public List<BaritonePathfinder.Waypoint> path = List.of();
        public final int[] pathIdx = new int[]{0};
        public int repathCooldown = 0;
        public Vec3 lastPos = Vec3.ZERO;
        public int stuckTicks = 0;
        public boolean flankLeft = RNG.nextBoolean();
        public boolean seekingCover = false;
        public int strafeDir = RNG.nextBoolean() ? 1 : -1;
        public int strafeSwapTicks = 25;

        public BotData(UUID entityId, String baseDisplayName, String name, boolean goldTeam, Difficulty difficulty, BotOrigin.Profile origin) {
            this.entityId = entityId;
            this.baseDisplayName = baseDisplayName;
            this.name = name;
            this.goldTeam = goldTeam;
            this.difficulty = difficulty;
            this.origin = origin;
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

        // Roll a random FPS Origin for this bot!
        BotOrigin.Profile origin = BotOrigin.rollRandom(null);

        String baseName = NAMES.get(Math.floorMod(NAME_SEQ.getAndIncrement(), NAMES.size()));
        String prefix = mode.teamBased ? (goldTeam ? "[GOLD] " : "[RED] ") : "[BOT] ";
        String baseDisplayName = prefix + baseName;
        String fullName = baseDisplayName + " [" + origin.displayName() + "]";
        ChatFormatting color = mode.teamBased ? (goldTeam ? ChatFormatting.GOLD : ChatFormatting.RED) : ChatFormatting.YELLOW;
        setBotNameTag(bot, baseDisplayName, origin.displayName(), color);

        // Unbreakable team helmet so bots never burn or lose team color
        ItemStack helm = new ItemStack(mode.teamBased ? (goldTeam ? Items.GOLDEN_HELMET : Items.RED_WOOL) : Items.IRON_HELMET);
        helm.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
        bot.setItemSlot(EquipmentSlot.HEAD, helm);
        if (mode.teamBased && goldTeam) {
            ItemStack chest = new ItemStack(Items.GOLDEN_CHESTPLATE);
            chest.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
            bot.setItemSlot(EquipmentSlot.CHEST, chest);
        }
        String startGun = mode == GameMode.GUN_GAME
                ? TaczHelper.GUN_GAME_LADDER.get(0)
                : (goldTeam ? "tacz:m4a1" : "tacz:ak47");
        bot.setItemSlot(EquipmentSlot.MAINHAND, TaczHelper.createGun(startGun, 30));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            bot.setDropChance(slot, 0.0f);
        }

        if (bot.getAttribute(Attributes.FOLLOW_RANGE) != null) {
            bot.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(80.0);
        }
        BotOrigin.applyToBot(bot, origin);

        bot.goalSelector.removeAllGoals(g -> true);
        bot.targetSelector.removeAllGoals(g -> true);

        BotData data = new BotData(bot.getUUID(), baseDisplayName, fullName, goldTeam, diff, origin);
        data.aimYaw = sp.yaw();
        data.aimPitch = 0f;
        data.aimInitialized = true;
        data.lastPos = bot.position();

        // Register in BOTS *before* addFreshEntity so EntityJoinLevelEvent recognizes it as live
        BOTS.put(bot.getUUID(), data);
        if (!lvl.addFreshEntity(bot)) {
            BOTS.remove(bot.getUUID());
        }
    }

    /**
     * Called from MatchManager when a bot gets hurt by an attacker:
     * alerts the bot immediately (realistic combat awareness) and triggers Thorns tank origins!
     */
    public static void onBotDamaged(LivingEntity botEntity, LivingEntity attacker, ServerLevel lvl) {
        BotData data = BOTS.get(botEntity.getUUID());
        if (data == null || attacker == null) return;
        data.recentAttackerId = attacker.getUUID();
        data.aggroMemoryTicks = 120;

        // Stoneguard / Golden Body / Golem close-quarters thorns reflection
        if (data.origin != null && data.origin.ability() == BotOrigin.AbilityType.THORNS_TANK
                && botEntity.distanceToSqr(attacker) < 16.0) {
            attacker.invulnerableTime = 0;
            attacker.hurt(lvl.damageSources().thorns(botEntity), 1.5f);
            lvl.sendParticles(ParticleTypes.CRIT, attacker.getX(), attacker.getY() + 1.0, attacker.getZ(), 4, 0.2, 0.2, 0.2, 0.05);
        }
    }

    /**
     * Called in Gun Game when a bot gets a kill: advances its weapon tier and rolls a brand-new Origin!
     */
    public static int advanceBotGunGame(Mob bot, GameMode mode) {
        BotData data = BOTS.get(bot.getUUID());
        if (data == null) return 0;
        data.gunGameTier++;
        int tier = Math.min(data.gunGameTier, TaczHelper.GUN_GAME_LADDER.size() - 1);
        bot.setItemSlot(EquipmentSlot.MAINHAND, TaczHelper.createGun(TaczHelper.GUN_GAME_LADDER.get(tier), 30));

        BotOrigin.Profile nextOrigin = BotOrigin.rollRandom(data.origin != null ? data.origin.id() : null);
        data.origin = nextOrigin;
        data.name = data.baseDisplayName + " [" + nextOrigin.displayName() + "]";
        ChatFormatting color = mode.teamBased ? (data.goldTeam ? ChatFormatting.GOLD : ChatFormatting.RED) : ChatFormatting.YELLOW;
        setBotNameTag(bot, data.baseDisplayName, nextOrigin.displayName(), color);
        BotOrigin.applyToBot(bot, nextOrigin);
        data.path = List.of(); // Recompute path with new Origin capabilities!
        return data.gunGameTier;
    }

    private static void setBotNameTag(Mob bot, String baseDisplayName, String originName, ChatFormatting teamColor) {
        bot.setCustomName(Component.literal(baseDisplayName).withStyle(teamColor)
                .append(Component.literal(" [" + originName + "]").withStyle(ChatFormatting.LIGHT_PURPLE)));
        bot.setCustomNameVisible(true);
    }

    public static void tick(MinecraftServer server, MatchManager mm) {
        if (BOTS.isEmpty()) return;
        ArenaMap map = mm.currentMap();
        GameMode mode = mm.currentMode();
        ServerLevel lvl = map.level(server);

        // Snapshot occupied ally tiles to reduce clumping
        Map<Boolean, Set<Long>> teamOccupied = new HashMap<>();
        teamOccupied.put(true, new HashSet<>());
        teamOccupied.put(false, new HashSet<>());
        for (BotData bd : BOTS.values()) {
            Entity e = lvl.getEntity(bd.entityId);
            if (e != null && e.isAlive()) {
                teamOccupied.get(bd.goldTeam).add(e.blockPosition().asLong());
            }
        }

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
                data.path = List.of();
            }

            bot.setTarget(null);
            bot.getNavigation().stop(); // BaritonePathfinder drives all movement!

            if (data.aggroMemoryTicks > 0) data.aggroMemoryTicks--;
            if (data.repathCooldown > 0) data.repathCooldown--;
            if (data.cooldown > 0) data.cooldown--;
            if (data.burstPauseTicks > 0) data.burstPauseTicks--;
            if (data.reloadTicks > 0) {
                data.reloadTicks--;
                if (data.reloadTicks == 0) {
                    data.ammoInMag = 24;
                    data.burstShots = 0;
                    data.seekingCover = false;
                }
            }

            // Detect stuck movement for immediate Baritone repath/unstuck
            if (bot.position().distanceToSqr(data.lastPos) < 0.015) {
                data.stuckTicks++;
            } else {
                data.stuckTicks = 0;
            }
            data.lastPos = bot.position();

            BaritonePathfinder.Capabilities navCap = data.origin != null
                    ? data.origin.navCap()
                    : BaritonePathfinder.Capabilities.DEFAULT;

            LivingEntity target = findBestTarget(lvl, bot, data, mode, mm);
            if (target != null) {
                double dist = bot.distanceTo(target);
                ExposureResult exp = computeExposure(lvl, bot, target);
                boolean hasLos = exp.exposure > 0.0;

                // Track target changes & sudden teleports (Enderian / Ender Pearl reaction delay!)
                if (!target.getUUID().equals(data.targetId)) {
                    data.targetId = target.getUUID();
                    data.lastTargetPos = target.position();
                    data.reactionTicks = data.difficulty.reactionTicks;
                    data.burstShots = 0;
                } else if (data.lastTargetPos != null && target.position().distanceToSqr(data.lastTargetPos) > 25.0) {
                    // Target blinked or pearled away! Realistic human re-acquisition delay
                    data.reactionTicks = data.difficulty.reactionTicks + 4;
                    data.path = List.of();
                }
                data.lastTargetPos = target.position();

                if (data.reactionTicks > 0) {
                    data.reactionTicks--;
                }

                // Smooth realistic aim tracking toward the visible point of the target (with light velocity lead)
                Vec3 aimPoint = exp.visiblePoint != null
                        ? exp.visiblePoint
                        : target.position().add(0, target.getBbHeight() * 0.65, 0);
                // Slight predictive lead for moving targets
                double leadScale = Math.min(0.45, dist * 0.012);
                Vec3 predictedAim = aimPoint.add(target.getDeltaMovement().scale(leadScale));
                float angleOffDeg = updateSmoothAim(bot, data, predictedAim);

                // Use active Origin combat powers intelligently!
                BotOrigin.tryUseAbility(lvl, bot, target, data, hasLos, dist, map.voidY);

                // Tactical state: reload/low-HP cover retreat vs firefight strafe vs Baritone 3D chase/flank
                float hpRatio = bot.getHealth() / Math.max(1f, bot.getMaxHealth());
                boolean wantCover = data.reloadTicks > 0 || (hpRatio < 0.32f && hasLos && dist < 24.0);

                if (wantCover) {
                    if (!data.seekingCover || data.path.isEmpty() || data.repathCooldown == 0) {
                        BlockPos cover = BaritonePathfinder.findCoverPos(lvl, bot, target.getEyePosition(), navCap, map.voidY);
                        if (cover != null) {
                            data.path = BaritonePathfinder.computePath(lvl, bot.blockPosition(), cover, navCap, map.voidY, teamOccupied.get(data.goldTeam));
                            data.pathIdx[0] = 0;
                            data.seekingCover = true;
                            data.repathCooldown = 20;
                        }
                    }
                    if (!BaritonePathfinder.stepAlongPath(bot, data.path, data.pathIdx, navCap)) {
                        // Already tucked behind cover; crouch/strafe slightly
                        bot.setSprinting(false);
                    }
                } else if (hasLos && dist <= 22.0 && dist >= 5.0) {
                    // Active firefight: tactical strafing + occasional bunny hop!
                    data.seekingCover = false;
                    performCombatStrafe(bot, target, data, dist, navCap);
                } else {
                    // Use Baritone 3D A* to close distance, flank around walls, climb, or parkour gaps!
                    data.seekingCover = false;
                    boolean needRepath = data.path.isEmpty()
                            || data.pathIdx[0] >= data.path.size()
                            || data.repathCooldown <= 0
                            || data.stuckTicks > 16;

                    if (needRepath) {
                        if (data.stuckTicks > 16) {
                            data.flankLeft = !data.flankLeft;
                            data.stuckTicks = 0;
                            if (bot.onGround()) {
                                bot.setDeltaMovement(bot.getDeltaMovement().add(0, 0.42, 0));
                                bot.hasImpulse = true;
                            }
                        }
                        BlockPos goalPos = (!hasLos && dist > 14.0 && RNG.nextFloat() < 0.55f)
                                ? BaritonePathfinder.findFlankGoal(lvl, bot.blockPosition(), target.blockPosition(), data.flankLeft, navCap, map.voidY)
                                : target.blockPosition();
                        data.path = BaritonePathfinder.computePath(lvl, bot.blockPosition(), goalPos, navCap, map.voidY, teamOccupied.get(data.goldTeam));
                        data.pathIdx[0] = 0;
                        data.repathCooldown = dist < 14.0 ? 12 : 22;
                    }
                    BaritonePathfinder.stepAlongPath(bot, data.path, data.pathIdx, navCap);
                }

                // Realistic shooting: requires LOS, reaction time elapsed, aimed close enough, ammo ready, burst not pausing
                if (hasLos && data.reactionTicks <= 0 && data.reloadTicks <= 0
                        && data.cooldown <= 0 && data.burstPauseTicks <= 0 && angleOffDeg < 16.0f) {
                    fireRealisticShot(lvl, bot, target, data, mm, exp, dist);
                }
            } else {
                // Objective roaming with Baritone 3D A*!
                data.targetId = null;
                data.lastTargetPos = null;
                boolean needRepath = data.path.isEmpty()
                        || data.pathIdx[0] >= data.path.size()
                        || data.repathCooldown <= 0
                        || data.stuckTicks > 18;
                if (needRepath) {
                    BlockPos objGoal = pickObjectiveGoal(bot, data, map, mode);
                    data.path = BaritonePathfinder.computePath(lvl, bot.blockPosition(), objGoal, navCap, map.voidY, teamOccupied.get(data.goldTeam));
                    data.pathIdx[0] = 0;
                    data.repathCooldown = 35;
                    data.stuckTicks = 0;
                }
                if (BaritonePathfinder.stepAlongPath(bot, data.path, data.pathIdx, navCap) && data.pathIdx[0] < data.path.size()) {
                    Vec3 lookAt = data.path.get(data.pathIdx[0]).center().add(0, bot.getEyeHeight(), 0);
                    updateSmoothAim(bot, data, lookAt);
                }
            }
        }
    }

    private static BlockPos pickObjectiveGoal(Mob bot, BotData data, ArenaMap map, GameMode mode) {
        if (mode == GameMode.DOMINATION && !map.domZones.isEmpty()) {
            ArenaMap.DomZone z = map.domZones.get(Math.abs(bot.getId() + bot.tickCount / 140) % map.domZones.size());
            return BlockPos.containing(z.x(), z.y(), z.z());
        }
        if (mode.teamBased) {
            ArenaMap.SpawnPoint opp = data.goldTeam ? map.blueSpawn : map.redSpawn;
            return BlockPos.containing(opp.x(), opp.y(), opp.z());
        }
        ArenaMap.SpawnPoint sp = map.ffaSpawns.get(Math.abs(bot.getId() + bot.tickCount / 160) % map.ffaSpawns.size());
        return BlockPos.containing(sp.x(), sp.y(), sp.z());
    }

    private static void performCombatStrafe(Mob bot, LivingEntity target, BotData data, double dist, BaritonePathfinder.Capabilities navCap) {
        data.strafeSwapTicks--;
        if (data.strafeSwapTicks <= 0 || bot.horizontalCollision) {
            data.strafeDir = -data.strafeDir;
            data.strafeSwapTicks = 16 + RNG.nextInt(22);
        }
        Vec3 toTarget = target.position().subtract(bot.position());
        double hLen = Math.hypot(toTarget.x, toTarget.z);
        if (hLen < 0.001) return;
        double fx = toTarget.x / hLen;
        double fz = toTarget.z / hLen;
        double sx = -fz * data.strafeDir;
        double sz = fx * data.strafeDir;

        // Backpedal if enemy is super close, advance slowly if >14m
        double forwardWeight = dist < 7.5 ? -0.45 : (dist > 15.0 ? 0.35 : 0.05);
        double speed = 0.21 * navCap.speedMultiplier();
        double vx = (sx * 0.85 + fx * forwardWeight) * speed;
        double vz = (sz * 0.85 + fz * forwardWeight) * speed;

        Vec3 vel = bot.getDeltaMovement();
        double vy = vel.y;
        // Agile origins occasionally bunny-hop during strafes!
        if (bot.onGround() && navCap.speedMultiplier() >= 1.1 && RNG.nextInt(32) == 0) {
            vy = 0.41;
        }
        bot.setDeltaMovement(vel.x * 0.4 + vx * 0.6, vy, vel.z * 0.4 + vz * 0.6);
        bot.hasImpulse = true;
    }

    /**
     * Smoothly rotates the bot's aim vector toward aimPoint at the bot's realistic turn rate.
     * Returns remaining angular error in degrees.
     */
    private static float updateSmoothAim(Mob bot, BotData data, Vec3 aimPoint) {
        Vec3 eye = bot.getEyePosition();
        double dx = aimPoint.x - eye.x;
        double dy = aimPoint.y - eye.y;
        double dz = aimPoint.z - eye.z;
        double hDist = Math.hypot(dx, dz);

        float desiredYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float desiredPitch = (float) (-(Mth.atan2(dy, hDist) * (180.0 / Math.PI)));

        if (!data.aimInitialized) {
            data.aimYaw = desiredYaw;
            data.aimPitch = desiredPitch;
            data.aimInitialized = true;
        }

        float maxTurn = data.difficulty.turnRateDegPerTick;
        float yawDiff = Mth.wrapDegrees(desiredYaw - data.aimYaw);
        float pitchDiff = desiredPitch - data.aimPitch;

        data.aimYaw = Mth.wrapDegrees(data.aimYaw + Mth.clamp(yawDiff, -maxTurn, maxTurn));
        data.aimPitch = Mth.clamp(data.aimPitch + Mth.clamp(pitchDiff, -maxTurn, maxTurn), -85f, 85f);

        bot.setYRot(data.aimYaw);
        bot.setYHeadRot(data.aimYaw);
        bot.setXRot(data.aimPitch);

        float remYaw = Math.abs(Mth.wrapDegrees(desiredYaw - data.aimYaw));
        float remPitch = Math.abs(desiredPitch - data.aimPitch);
        return (float) Math.hypot(remYaw, remPitch);
    }

    /**
     * Physically realistic 3D raycast gunshot!
     * - Perturbs the bot's current aim vector by a Gaussian cone whose angular spread depends on:
     *   weapon difficulty, burst recoil bloom, bot movement, target lateral speed, airborne state, stealth.
     * - Raycasts against BOTH solid blocks (cover!) AND the target's ACTUAL LIVE AABB hitbox!
     *   -> Small Origins (Inchling / Tiny) or crouching/peeking players naturally subtend a smaller cone
     *      and are genuinely much harder for bots to hit!
     *   -> Large Origins (Golem) naturally present a larger target!
     * - Renders real bullet tracer lines & wall impact puffs on both hits and misses.
     */
    private static void fireRealisticShot(ServerLevel lvl, Mob bot, LivingEntity target, BotData data,
                                          MatchManager mm, ExposureResult exp, double dist) {
        if (!target.isAlive() || target.isDeadOrDying()) return;
        if (mm.isTeammate(bot.getUUID(), target.getUUID())) return;

        // Compute realistic angular spread (radians)
        double spread = data.difficulty.baseSpreadRad;
        // Burst recoil bloom
        spread += data.burstShots * 0.0085;
        // Bot own movement/airborne bloom
        double botSpeed = bot.getDeltaMovement().horizontalDistance();
        spread += botSpeed * 0.045;
        if (!bot.onGround()) spread += 0.022;

        // Target lateral velocity (perpendicular speed / distance = angular velocity in rad/tick!)
        Vec3 from = bot.getEyePosition();
        Vec3 toTarget = (exp.visiblePoint != null ? exp.visiblePoint : target.position().add(0, target.getBbHeight() * 0.6, 0)).subtract(from);
        Vec3 dirToTarget = toTarget.normalize();
        Vec3 tVel = target.getDeltaMovement();
        Vec3 radialComp = dirToTarget.scale(tVel.dot(dirToTarget));
        double perpSpeed = tVel.subtract(radialComp).length();
        double angularVel = perpSpeed / Math.max(3.0, dist);
        spread += angularVel * 0.85;

        // Airborne/flying/crouching/invisible evasion realism
        if (!target.onGround()) spread += 0.015;
        if (target.isCrouching()) spread += 0.006;
        if (target.hasEffect(MobEffects.INVISIBILITY)) spread += 0.075;

        // Extra realism penalty when aiming at very small Origins (harder for human/bot eyes to track tiny targets)
        double targetSize = target.getBbWidth() * target.getBbHeight(); // normal player = 0.6 * 1.8 = 1.08
        if (targetSize < 0.7) {
            spread += (0.7 - targetSize) * 0.028;
        }

        // Convert smoothed aim yaw/pitch + Gaussian angular spread into actual 3D bullet direction
        float shotYaw = data.aimYaw + (float) Math.toDegrees(RNG.nextGaussian() * spread);
        float shotPitch = Mth.clamp(data.aimPitch + (float) Math.toDegrees(RNG.nextGaussian() * spread), -88f, 88f);
        Vec3 bulletDir = Vec3.directionFromRotation(shotPitch, shotYaw).normalize();

        double maxRange = Math.min(72.0, dist + 14.0);
        Vec3 end = from.add(bulletDir.scale(maxRange));

        // 1. Block collision clip (cover blocks stop bullets!)
        HitResult blockHit = lvl.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bot));
        Vec3 impactPoint = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : end;

        // 2. Real ray-vs-AABB intersection against target's ACTUAL live bounding box!
        // Use a tiny 0.04m bullet radius (true bullet width) so small hitboxes stay genuinely tiny!
        AABB targetBox = target.getBoundingBox().inflate(0.04);
        Optional<Vec3> entityHit = targetBox.clip(from, impactPoint);

        boolean hitTarget = entityHit.isPresent();
        Vec3 tracerEnd = hitTarget ? entityHit.get() : impactPoint;

        // Sound & realistic tracer line
        lvl.playSound(null, bot.blockPosition(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 0.65f, 1.85f);
        double tracerLen = from.distanceTo(tracerEnd);
        int steps = Math.max(3, Math.min(14, (int) (tracerLen / 2.2)));
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            Vec3 pt = from.lerp(tracerEnd, t);
            lvl.sendParticles(ParticleTypes.SMOKE, pt.x, pt.y, pt.z, 1, 0, 0, 0, 0);
        }

        if (hitTarget) {
            Vec3 hitPos = entityHit.get();
            // Check headshot (top 26% of target's live bounding box)
            double relY = (hitPos.y - targetBox.minY) / Math.max(0.1, targetBox.getYsize());
            boolean headshot = relY >= 0.74;

            float dmg = data.difficulty.damage * (headshot ? 1.35f : 1.0f);
            // Asura Origin berserk: deals +25% damage when below 50% HP!
            if (data.origin != null && data.origin.ability() == BotOrigin.AbilityType.BERSERK
                    && bot.getHealth() < bot.getMaxHealth() * 0.5f) {
                dmg *= 1.25f;
            }
            // Realistic slight long-range damage falloff beyond 32m
            if (dist > 32.0) {
                dmg *= (float) Math.max(0.6, 1.0 - (dist - 32.0) * 0.012);
            }

            target.invulnerableTime = 0;
            target.hurt(lvl.damageSources().mobAttack(bot), dmg);
            if (headshot) {
                lvl.sendParticles(ParticleTypes.CRIT, hitPos.x, hitPos.y, hitPos.z, 4, 0.08, 0.08, 0.08, 0.04);
            }
            // Frostborn bots chill targets on bullet hits!
            if (data.origin != null && data.origin.ability() == BotOrigin.AbilityType.FROST_HIT) {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0));
                lvl.sendParticles(ParticleTypes.SNOWFLAKE, hitPos.x, hitPos.y, hitPos.z, 4, 0.15, 0.15, 0.15, 0.02);
            }
        } else if (blockHit.getType() != HitResult.Type.MISS) {
            // Bullet whizzed past / hit cover wall: visible impact puff!
            lvl.sendParticles(ParticleTypes.CRIT, impactPoint.x, impactPoint.y, impactPoint.z, 2, 0.05, 0.05, 0.05, 0.02);
        }

        // Update magazine, burst recoil & reload cycle
        data.ammoInMag--;
        data.burstShots++;
        int interval = data.difficulty.fireIntervalTicks;
        if (data.origin != null && data.origin.ability() == BotOrigin.AbilityType.BERSERK
                && bot.getHealth() < bot.getMaxHealth() * 0.5f) {
            interval = Math.max(4, (int) (interval * 0.75));
        }
        data.cooldown = interval;

        if (data.ammoInMag <= 0) {
            data.reloadTicks = 34; // Realistic reload window -> bot retreats behind cover!
            data.burstShots = 0;
            lvl.playSound(null, bot.blockPosition(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.HOSTILE, 0.45f, 1.6f);
        } else if (data.burstShots >= 4 + RNG.nextInt(3)) {
            // Short recoil reset pause between bursts
            data.burstPauseTicks = 9 + RNG.nextInt(6);
            data.burstShots = 0;
        }
    }

    private record ExposureResult(double exposure, Vec3 visiblePoint) {}

    /**
     * Multi-point raycast against the target's actual live AABB (head, chest, center, left, right)
     * so peeking/head-glitching/cover is 100% realistic.
     */
    private static ExposureResult computeExposure(ServerLevel lvl, LivingEntity from, LivingEntity to) {
        Vec3 start = from.getEyePosition();
        AABB box = to.getBoundingBox();
        double cx = (box.minX + box.maxX) * 0.5;
        double cz = (box.minZ + box.maxZ) * 0.5;
        double h = box.getYsize();
        double hw = box.getXsize() * 0.35;

        Vec3[] samplePoints = new Vec3[]{
                new Vec3(cx, box.minY + h * 0.85, cz), // Head
                new Vec3(cx, box.minY + h * 0.58, cz), // Chest
                new Vec3(cx, box.minY + h * 0.32, cz), // Lower torso
                new Vec3(cx + hw, box.minY + h * 0.55, cz), // Side A
                new Vec3(cx - hw, box.minY + h * 0.55, cz)  // Side B
        };

        int visible = 0;
        Vec3 firstVisible = null;
        for (Vec3 pt : samplePoints) {
            HitResult hit = lvl.clip(new ClipContext(start, pt, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from));
            if (hit.getType() == HitResult.Type.MISS) {
                visible++;
                // Prefer chest/center aim over head if visible, or head if peeking over cover
                if (firstVisible == null || visible == 2) {
                    firstVisible = pt;
                }
            }
        }
        return new ExposureResult(visible / (double) samplePoints.length, firstVisible);
    }

    private static LivingEntity findBestTarget(ServerLevel lvl, Mob bot, BotData data, GameMode mode, MatchManager mm) {
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;

        // Prioritize anyone who recently shot this bot!
        UUID aggroId = data.aggroMemoryTicks > 0 ? data.recentAttackerId : null;

        for (ServerPlayer p : lvl.players()) {
            if (!p.isAlive() || p.isSpectator() || p.isCreative()) continue;
            if (mm.isTeammate(bot.getUUID(), p.getUUID())) continue;
            double score = evaluateTargetScore(lvl, bot, p, aggroId);
            if (score < bestScore) {
                bestScore = score;
                best = p;
            }
        }
        for (BotData other : BOTS.values()) {
            if (other.entityId.equals(data.entityId)) continue;
            if (mm.isTeammate(bot.getUUID(), other.entityId)) continue;
            Entity e = lvl.getEntity(other.entityId);
            if (e instanceof LivingEntity le && le.isAlive()) {
                double score = evaluateTargetScore(lvl, bot, le, aggroId);
                if (score < bestScore) {
                    bestScore = score;
                    best = le;
                }
            }
        }
        return best;
    }

    private static double evaluateTargetScore(ServerLevel lvl, Mob bot, LivingEntity cand, UUID aggroId) {
        double dist = bot.distanceTo(cand);
        boolean isAggro = aggroId != null && aggroId.equals(cand.getUUID());

        // Realistic stealth awareness: invisible targets or tiny crouching targets have much shorter detection range
        double maxDetect = 68.0;
        if (cand.hasEffect(MobEffects.INVISIBILITY) && !isAggro) {
            maxDetect = 11.0;
        } else if (cand.isCrouching() && cand.getBbHeight() < 1.2 && !isAggro) {
            maxDetect = 32.0;
        }
        if (dist > maxDetect) return Double.MAX_VALUE;

        // Prefer targets in direct line of sight, and strongly prioritize whoever is actively shooting us!
        ExposureResult exp = computeExposure(lvl, bot, cand);
        double score = dist;
        if (exp.exposure > 0.0) {
            score *= 0.55; // Visible targets strongly preferred over occluded ones
        }
        if (isAggro) {
            score *= 0.5;
        }
        return score;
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
