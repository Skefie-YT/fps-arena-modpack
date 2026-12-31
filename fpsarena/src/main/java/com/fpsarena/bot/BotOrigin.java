package com.fpsarena.bot;

import com.fpsarena.origins.OriginHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Random;

/**
 * Gives FPS Arena bots the full 31-Origin roster from NeoOrigins, complete with:
 * - Authentic physical scaling (Inchling/Tiny small hitboxes, Golem/Stoneguard large tank builds)
 * - Origin HP, armor, knockback resistance, movement speed, jump height, safe fall distance
 * - Baritone pathfinding capabilities tailored to each Origin (wall-climbing, fly-hops, 1-block crawl)
 * - Active tactical Origin abilities used intelligently during firefights!
 */
public final class BotOrigin {
    private static final Random RNG = new Random();

    public record Profile(
            String id,
            String displayName,
            double scale,
            double maxHealth,
            double speed,
            double armor,
            double knockbackResist,
            double gravityMult,
            double jumpMult,
            BaritonePathfinder.Capabilities navCap,
            ParticleOptions auraParticle,
            AbilityType ability,
            int abilityCooldownTicks
    ) {}

    public enum AbilityType {
        NONE,
        BLINK,           // Enderian, Voidwalker, Sword Immortal
        AIR_LAUNCH,      // Elytrian, Hiveling, Breeze, Air Mage, Windwalker
        FIREBALL,        // Fire Mage, Blazeling, Cinderborn, Draconic
        FROST_HIT,       // Frostborn (passive on-hit slow + ice burst)
        WEB_SHOT,        // Arachnid
        GRAVITY_PULL,    // Gravity Mage
        EARTH_SLAM,      // Earth Mage
        PETRIFY_GAZE,    // Gorgon
        SHELL_GUARD,     // Shulk, Iron Monk, Automaton
        THORNS_TANK,     // Stoneguard, Golden Body, Golem
        BERSERK,         // Asura (faster + harder hitting at low HP)
        QI_BURST,        // Qi Cultivator
        POUNCE           // Feline, Sylvan, Avian
    }

    private BotOrigin() {}

    public static Profile rollRandom(String excludeId) {
        List<OriginHelper.OriginEntry> pool = OriginHelper.POOL;
        OriginHelper.OriginEntry picked;
        if (pool.size() > 1 && excludeId != null) {
            do {
                picked = pool.get(RNG.nextInt(pool.size()));
            } while (picked.id().equals(excludeId));
        } else {
            picked = pool.get(RNG.nextInt(pool.size()));
        }
        return profileFor(picked.id(), picked.displayName());
    }

    public static Profile profileFor(String id, String displayName) {
        String key = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return switch (key) {
            case "inchling" -> new Profile(id, displayName, 0.38, 14.0, 0.35, 0.0, 0.0, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 7, true, true, false, true, 1.18),
                    ParticleTypes.HAPPY_VILLAGER, AbilityType.NONE, 120);
            case "tiny" -> new Profile(id, displayName, 0.55, 16.0, 0.34, 0.0, 0.0, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 6, true, true, false, true, 1.14),
                    ParticleTypes.CRIT, AbilityType.NONE, 120);
            case "dwarf" -> new Profile(id, displayName, 0.78, 24.0, 0.28, 6.0, 0.4, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 5, true, false, false, false, 0.96),
                    ParticleTypes.SMOKE, AbilityType.SHELL_GUARD, 140);
            case "golem" -> new Profile(id, displayName, 1.28, 34.0, 0.24, 10.0, 0.85, 1.0, 0.95,
                    new BaritonePathfinder.Capabilities(1, 5, false, false, false, false, 0.84),
                    ParticleTypes.WAX_OFF, AbilityType.THORNS_TANK, 140);
            case "stoneguard" -> new Profile(id, displayName, 1.12, 28.0, 0.26, 8.0, 0.7, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 5, true, false, false, false, 0.90),
                    ParticleTypes.ASH, AbilityType.THORNS_TANK, 130);
            case "golden_body" -> new Profile(id, displayName, 1.12, 30.0, 0.27, 9.0, 0.75, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 5, true, false, false, false, 0.92),
                    ParticleTypes.WAX_ON, AbilityType.THORNS_TANK, 130);
            case "shulk" -> new Profile(id, displayName, 1.02, 26.0, 0.28, 8.0, 0.4, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 5, true, false, false, false, 0.95),
                    ParticleTypes.PORTAL, AbilityType.SHELL_GUARD, 130);
            case "automaton" -> new Profile(id, displayName, 1.05, 26.0, 0.28, 7.0, 0.5, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 5, true, false, false, false, 0.96),
                    ParticleTypes.ELECTRIC_SPARK, AbilityType.SHELL_GUARD, 130);
            case "iron_monk" -> new Profile(id, displayName, 1.02, 26.0, 0.30, 6.0, 0.5, 1.0, 1.05,
                    new BaritonePathfinder.Capabilities(1, 6, true, false, false, false, 1.04),
                    ParticleTypes.CLOUD, AbilityType.SHELL_GUARD, 120);
            case "avian" -> new Profile(id, displayName, 0.95, 18.0, 0.35, 0.0, 0.0, 0.65, 1.12,
                    new BaritonePathfinder.Capabilities(2, 16, true, false, false, false, 1.18),
                    ParticleTypes.CLOUD, AbilityType.POUNCE, 95);
            case "feline" -> new Profile(id, displayName, 0.94, 18.0, 0.36, 0.0, 0.0, 0.92, 1.32,
                    new BaritonePathfinder.Capabilities(2, 14, true, false, false, false, 1.22),
                    ParticleTypes.CRIT, AbilityType.POUNCE, 85);
            case "sylvan" -> new Profile(id, displayName, 0.96, 20.0, 0.34, 2.0, 0.0, 1.0, 1.12,
                    new BaritonePathfinder.Capabilities(1, 7, true, false, false, false, 1.14),
                    ParticleTypes.SPORE_BLOSSOM_AIR, AbilityType.POUNCE, 100);
            case "arachnid" -> new Profile(id, displayName, 0.92, 18.0, 0.33, 0.0, 0.0, 1.0, 1.05,
                    new BaritonePathfinder.Capabilities(1, 7, true, true, false, false, 1.12),
                    ParticleTypes.SMOKE, AbilityType.WEB_SHOT, 110);
            case "elytrian" -> new Profile(id, displayName, 0.98, 17.0, 0.32, 0.0, 0.0, 0.62, 1.15,
                    new BaritonePathfinder.Capabilities(2, 18, true, false, true, false, 1.12),
                    ParticleTypes.CLOUD, AbilityType.AIR_LAUNCH, 90);
            case "hiveling" -> new Profile(id, displayName, 0.85, 18.0, 0.33, 0.0, 0.0, 0.65, 1.15,
                    new BaritonePathfinder.Capabilities(2, 16, true, false, true, false, 1.14),
                    ParticleTypes.FALLING_NECTAR, AbilityType.AIR_LAUNCH, 95);
            case "breeze" -> new Profile(id, displayName, 0.95, 18.0, 0.36, 0.0, 0.0, 0.62, 1.28,
                    new BaritonePathfinder.Capabilities(2, 18, true, false, true, false, 1.22),
                    ParticleTypes.SMALL_GUST, AbilityType.AIR_LAUNCH, 80);
            case "air_mage" -> new Profile(id, displayName, 0.98, 19.0, 0.34, 0.0, 0.0, 0.70, 1.20,
                    new BaritonePathfinder.Capabilities(2, 16, true, false, true, false, 1.15),
                    ParticleTypes.CLOUD, AbilityType.AIR_LAUNCH, 85);
            case "windwalker" -> new Profile(id, displayName, 0.96, 19.0, 0.37, 0.0, 0.0, 0.65, 1.25,
                    new BaritonePathfinder.Capabilities(2, 18, true, true, true, false, 1.24),
                    ParticleTypes.SMALL_GUST, AbilityType.AIR_LAUNCH, 75);
            case "enderian" -> new Profile(id, displayName, 1.05, 20.0, 0.32, 0.0, 0.0, 1.0, 1.05,
                    new BaritonePathfinder.Capabilities(1, 6, true, false, false, false, 1.08),
                    ParticleTypes.PORTAL, AbilityType.BLINK, 85);
            case "voidwalker" -> new Profile(id, displayName, 1.00, 19.0, 0.33, 0.0, 0.0, 1.0, 1.05,
                    new BaritonePathfinder.Capabilities(1, 7, true, false, false, false, 1.12),
                    ParticleTypes.REVERSE_PORTAL, AbilityType.BLINK, 75);
            case "sword_immortal" -> new Profile(id, displayName, 1.00, 22.0, 0.34, 3.0, 0.15, 0.78, 1.15,
                    new BaritonePathfinder.Capabilities(2, 14, true, false, true, false, 1.16),
                    ParticleTypes.ENCHANTED_HIT, AbilityType.BLINK, 85);
            case "blazeling", "cinderborn", "fire_mage" -> new Profile(id, displayName, 1.00, 21.0, 0.31, 2.0, 0.1, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 6, true, false, false, false, 1.05),
                    ParticleTypes.FLAME, AbilityType.FIREBALL, 95);
            case "draconic" -> new Profile(id, displayName, 1.12, 26.0, 0.31, 5.0, 0.35, 0.85, 1.1,
                    new BaritonePathfinder.Capabilities(1, 10, true, false, true, false, 1.06),
                    ParticleTypes.DRAGON_BREATH, AbilityType.FIREBALL, 95);
            case "frostborn" -> new Profile(id, displayName, 1.00, 22.0, 0.31, 3.0, 0.15, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 6, true, false, false, false, 1.04),
                    ParticleTypes.SNOWFLAKE, AbilityType.FROST_HIT, 90);
            case "gravity_mage" -> new Profile(id, displayName, 1.00, 20.0, 0.31, 1.0, 0.2, 0.82, 1.1,
                    new BaritonePathfinder.Capabilities(1, 10, true, false, false, false, 1.06),
                    ParticleTypes.PORTAL, AbilityType.GRAVITY_PULL, 110);
            case "earth_mage" -> new Profile(id, displayName, 1.06, 25.0, 0.28, 6.0, 0.5, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 5, true, false, false, false, 0.96),
                    ParticleTypes.CAMPFIRE_COSY_SMOKE, AbilityType.EARTH_SLAM, 100);
            case "gorgon" -> new Profile(id, displayName, 1.04, 24.0, 0.27, 5.0, 0.45, 1.0, 1.0,
                    new BaritonePathfinder.Capabilities(1, 5, true, false, false, false, 0.93),
                    ParticleTypes.HAPPY_VILLAGER, AbilityType.PETRIFY_GAZE, 115);
            case "asura" -> new Profile(id, displayName, 0.98, 17.0, 0.34, 0.0, 0.1, 1.0, 1.1,
                    new BaritonePathfinder.Capabilities(1, 8, true, false, false, false, 1.15),
                    ParticleTypes.CRIMSON_SPORE, AbilityType.BERSERK, 60);
            case "qi_cultivator" -> new Profile(id, displayName, 1.00, 22.0, 0.33, 4.0, 0.25, 0.90, 1.15,
                    new BaritonePathfinder.Capabilities(2, 10, true, false, false, false, 1.12),
                    ParticleTypes.SOUL_FIRE_FLAME, AbilityType.QI_BURST, 90);
            default -> new Profile(id, displayName, 1.0, 20.0, 0.31, 0.0, 0.0, 1.0, 1.0,
                    BaritonePathfinder.Capabilities.DEFAULT, ParticleTypes.CRIT, AbilityType.NONE, 120);
        };
    }

    /**
     * Applies this Origin's physical attributes (scale, max HP, speed, armor, gravity, jump, knockback resist) to the bot.
     */
    public static void applyToBot(Mob bot, Profile p) {
        setAttr(bot, Attributes.SCALE, p.scale());
        setAttr(bot, Attributes.MAX_HEALTH, p.maxHealth());
        setAttr(bot, Attributes.MOVEMENT_SPEED, p.speed());
        setAttr(bot, Attributes.ARMOR, p.armor());
        setAttr(bot, Attributes.KNOCKBACK_RESISTANCE, p.knockbackResist());
        setAttr(bot, Attributes.SAFE_FALL_DISTANCE, p.navCap().maxSafeFall());
        setAttr(bot, Attributes.GRAVITY, 0.08 * p.gravityMult());
        setAttr(bot, Attributes.JUMP_STRENGTH, 0.42 * p.jumpMult());
        bot.setHealth((float) Math.min(bot.getHealth(), p.maxHealth()));
        if (bot.tickCount < 5) {
            bot.setHealth((float) p.maxHealth());
        }
        bot.refreshDimensions();
    }

    private static void setAttr(Mob bot, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double val) {
        AttributeInstance inst = bot.getAttribute(attr);
        if (inst != null) {
            inst.setBaseValue(val);
        }
    }

    /**
     * Executes active tactical Origin abilities when off cooldown and situationally smart.
     */
    public static boolean tryUseAbility(ServerLevel lvl, Mob bot, LivingEntity target, BotManager.BotData data,
                                        boolean hasLos, double dist, double voidY) {
        Profile p = data.origin;
        if (p == null || p.ability() == AbilityType.NONE) return false;

        // Ambient Origin aura particles every ~16 ticks so players can visually read enemy Origins
        if ((bot.tickCount + bot.getId()) % 16 == 0 && p.auraParticle() != null) {
            lvl.sendParticles(p.auraParticle(), bot.getX(), bot.getY() + bot.getBbHeight() * 0.6, bot.getZ(),
                    2, bot.getBbWidth() * 0.4, bot.getBbHeight() * 0.25, bot.getBbWidth() * 0.4, 0.01);
        }

        if (data.abilityCooldown > 0) {
            data.abilityCooldown--;
            return false;
        }

        float hpRatio = bot.getHealth() / Math.max(1f, bot.getMaxHealth());

        switch (p.ability()) {
            case BLINK -> {
                // Escape blink behind cover when hurt, or aggressive flank blink at mid range
                if (hpRatio < 0.45f) {
                    BlockPos cover = BaritonePathfinder.findCoverPos(lvl, bot, target.getEyePosition(), p.navCap(), voidY);
                    if (cover != null && cover.distToCenterSqr(bot.position()) > 9.0) {
                        doBlink(lvl, bot, cover.getX() + 0.5, cover.getY() + 0.1, cover.getZ() + 0.5);
                        data.abilityCooldown = p.abilityCooldownTicks();
                        return true;
                    }
                } else if (dist > 10.0 && dist < 24.0 && hasLos) {
                    // Sideways flank blink!
                    Vec3 toTarget = target.position().subtract(bot.position());
                    Vec3 side = new Vec3(-toTarget.z, 0, toTarget.x).normalize().scale(RNG.nextBoolean() ? 6.5 : -6.5);
                    Vec3 dest = bot.position().add(toTarget.normalize().scale(4.0)).add(side);
                    BlockPos bp = BlockPos.containing(dest.x, dest.y, dest.z);
                    if (lvl.getBlockState(bp).isAir() && lvl.getBlockState(bp.above()).isAir() && !lvl.getBlockState(bp.below()).isAir()) {
                        doBlink(lvl, bot, bp.getX() + 0.5, bp.getY(), bp.getZ() + 0.5);
                        data.abilityCooldown = p.abilityCooldownTicks();
                        return true;
                    }
                }
            }
            case AIR_LAUNCH -> {
                if (bot.onGround() && hasLos && dist > 6.0 && dist < 26.0) {
                    Vec3 side = target.position().subtract(bot.position());
                    Vec3 perp = new Vec3(-side.z, 0, side.x).normalize().scale(RNG.nextBoolean() ? 0.42 : -0.42);
                    bot.setDeltaMovement(perp.x, 0.72, perp.z);
                    bot.hasImpulse = true;
                    lvl.sendParticles(ParticleTypes.CLOUD, bot.getX(), bot.getY(), bot.getZ(), 10, 0.4, 0.1, 0.4, 0.08);
                    lvl.playSound(null, bot.blockPosition(), SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.HOSTILE, 0.7f, 1.3f);
                    data.abilityCooldown = p.abilityCooldownTicks();
                    return true;
                }
            }
            case POUNCE -> {
                if (bot.onGround() && hasLos && dist > 5.0 && dist < 18.0) {
                    Vec3 dir = target.position().subtract(bot.position()).normalize();
                    Vec3 perp = new Vec3(-dir.z, 0, dir.x).scale(RNG.nextBoolean() ? 0.35 : -0.35);
                    bot.setDeltaMovement(dir.x * 0.45 + perp.x, 0.54, dir.z * 0.45 + perp.z);
                    bot.hasImpulse = true;
                    lvl.sendParticles(ParticleTypes.CRIT, bot.getX(), bot.getY() + 0.2, bot.getZ(), 6, 0.3, 0.1, 0.3, 0.05);
                    data.abilityCooldown = p.abilityCooldownTicks();
                    return true;
                }
            }
            case FIREBALL -> {
                if (hasLos && dist > 6.0 && dist < 26.0) {
                    Vec3 from = bot.getEyePosition();
                    Vec3 to = target.position().add(0, target.getBbHeight() * 0.5, 0);
                    Vec3 dir = to.subtract(from).normalize();
                    for (int i = 1; i <= 10; i++) {
                        Vec3 pt = from.add(dir.scale(i * (dist / 10.0)));
                        lvl.sendParticles(ParticleTypes.FLAME, pt.x, pt.y, pt.z, 2, 0.08, 0.08, 0.08, 0.02);
                    }
                    lvl.playSound(null, bot.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 0.7f, 1.1f);
                    // Size-aware chance to splash-hit target
                    double sizeHit = Math.min(0.85, 0.55 * (target.getBbWidth() / 0.6));
                    if (RNG.nextDouble() < sizeHit) {
                        target.invulnerableTime = 0;
                        target.hurt(lvl.damageSources().mobAttack(bot), 3.0f);
                        target.igniteForSeconds(2);
                    }
                    data.abilityCooldown = p.abilityCooldownTicks();
                    return true;
                }
            }
            case WEB_SHOT -> {
                if (hasLos && dist > 4.0 && dist < 18.0) {
                    Vec3 from = bot.getEyePosition();
                    Vec3 dir = target.getEyePosition().subtract(from).normalize();
                    for (int i = 1; i <= 8; i++) {
                        Vec3 pt = from.add(dir.scale(i * (dist / 8.0)));
                        lvl.sendParticles(ParticleTypes.CLOUD, pt.x, pt.y, pt.z, 1, 0.05, 0.05, 0.05, 0.0);
                    }
                    if (RNG.nextDouble() < 0.65 * Math.min(1.0, target.getBbWidth() / 0.6)) {
                        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1));
                    }
                    data.abilityCooldown = p.abilityCooldownTicks();
                    return true;
                }
            }
            case GRAVITY_PULL -> {
                if (hasLos && dist > 5.0 && dist < 16.0) {
                    Vec3 pull = bot.position().subtract(target.position()).normalize().scale(0.55);
                    target.setDeltaMovement(target.getDeltaMovement().add(pull.x, 0.22, pull.z));
                    target.hurtMarked = true;
                    lvl.sendParticles(ParticleTypes.PORTAL, target.getX(), target.getY() + 0.8, target.getZ(), 14, 0.4, 0.5, 0.4, 0.1);
                    lvl.playSound(null, target.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.5f, 0.6f);
                    data.abilityCooldown = p.abilityCooldownTicks();
                    return true;
                }
            }
            case EARTH_SLAM -> {
                if (dist < 6.0 && bot.onGround()) {
                    Vec3 push = target.position().subtract(bot.position()).normalize().scale(0.75);
                    target.setDeltaMovement(target.getDeltaMovement().add(push.x, 0.42, push.z));
                    target.hurtMarked = true;
                    target.invulnerableTime = 0;
                    target.hurt(lvl.damageSources().mobAttack(bot), 3.0f);
                    lvl.sendParticles(ParticleTypes.EXPLOSION, bot.getX(), bot.getY() + 0.2, bot.getZ(), 2, 0.8, 0.1, 0.8, 0.0);
                    lvl.playSound(null, bot.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.6f, 0.9f);
                    data.abilityCooldown = p.abilityCooldownTicks();
                    return true;
                }
            }
            case PETRIFY_GAZE -> {
                if (hasLos && dist < 14.0) {
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 35, 1));
                    lvl.sendParticles(ParticleTypes.WITCH, target.getX(), target.getY() + target.getEyeHeight(), target.getZ(), 6, 0.2, 0.2, 0.2, 0.02);
                    data.abilityCooldown = p.abilityCooldownTicks();
                    return true;
                }
            }
            case SHELL_GUARD -> {
                if (hpRatio < 0.55f) {
                    bot.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 50, 0, false, true));
                    lvl.sendParticles(ParticleTypes.ENCHANT, bot.getX(), bot.getY() + 1.0, bot.getZ(), 10, 0.4, 0.5, 0.4, 0.05);
                    data.abilityCooldown = p.abilityCooldownTicks();
                    return true;
                }
            }
            case QI_BURST -> {
                if (hasLos && dist > 4.0 && dist < 18.0) {
                    Vec3 from = bot.getEyePosition();
                    Vec3 dir = target.getEyePosition().subtract(from).normalize();
                    for (int i = 1; i <= 8; i++) {
                        Vec3 pt = from.add(dir.scale(i * (dist / 8.0)));
                        lvl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pt.x, pt.y, pt.z, 1, 0.05, 0.05, 0.05, 0.01);
                    }
                    if (RNG.nextDouble() < 0.6 * Math.min(1.0, target.getBbWidth() / 0.6)) {
                        target.invulnerableTime = 0;
                        target.hurt(lvl.damageSources().mobAttack(bot), 2.5f);
                        target.setDeltaMovement(target.getDeltaMovement().add(dir.x * 0.45, 0.15, dir.z * 0.45));
                        target.hurtMarked = true;
                    }
                    data.abilityCooldown = p.abilityCooldownTicks();
                    return true;
                }
            }
            default -> {}
        }
        return false;
    }

    private static void doBlink(ServerLevel lvl, Mob bot, double tx, double ty, double tz) {
        lvl.sendParticles(ParticleTypes.PORTAL, bot.getX(), bot.getY() + 0.8, bot.getZ(), 16, 0.35, 0.5, 0.35, 0.1);
        lvl.playSound(null, bot.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.8f, 1.15f);
        bot.teleportTo(tx, ty, tz);
        lvl.sendParticles(ParticleTypes.PORTAL, tx, ty + 0.8, tz, 16, 0.35, 0.5, 0.35, 0.1);
        lvl.playSound(null, bot.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 0.8f, 1.25f);
    }
}
