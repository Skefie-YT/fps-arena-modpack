package com.fpsarena.game;

import com.fpsarena.FpsArena;
import com.fpsarena.arena.ArenaMap;
import com.fpsarena.bot.BotManager;
import com.fpsarena.loadout.ShopCatalog;
import com.fpsarena.origins.OriginHelper;
import com.fpsarena.profile.ProfileManager;
import com.fpsarena.range.ShootingRange;
import com.fpsarena.tacz.TaczHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import java.util.*;

@EventBusSubscriber(modid = FpsArena.MODID)
public final class MatchManager {
    public enum Phase { WAITING, VOTING, COUNTDOWN, PLAYING, ENDING }

    public static final MatchManager INSTANCE = new MatchManager();

    private Phase phase = Phase.WAITING;
    private int phaseTicks = 0;
    private ArenaMap currentMap = ArenaMap.get("cirrus_park");
    private GameMode currentMode = GameMode.TDM;

    private int goldScore = 0;
    private int redScore = 0;
    private final Map<UUID, Boolean> teams = new HashMap<>(); // true = GOLD, false = RED
    private final Set<UUID> queue = new HashSet<>();
    private final Map<UUID, Integer> matchKills = new HashMap<>();
    private final Map<UUID, Integer> matchDeaths = new HashMap<>();
    private final Map<UUID, Integer> gunGameTier = new HashMap<>();
    private final Map<String, Integer> domOwners = new HashMap<>(); // 0=neutral, 1=gold, -1=red

    private final ServerBossEvent bossBar = new ServerBossEvent(
            Component.literal("FPS Arena"), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.PROGRESS);

    private static final Random RNG = new Random();

    private MatchManager() {}

    public Phase phase() { return phase; }
    public ArenaMap currentMap() { return currentMap; }
    public GameMode currentMode() { return currentMode; }
    public boolean isGold(UUID id) { return teams.getOrDefault(id, true); }

    /**
     * Only returns true when BOTH UUIDs are explicitly tracked combatants on the same team.
     * Never defaults untracked/orphaned entities to teammate!
     */
    public boolean isTeammate(UUID a, UUID b) {
        if (!currentMode.teamBased) return false;
        Boolean ta = teamOf(a);
        Boolean tb = teamOf(b);
        return ta != null && tb != null && ta.equals(tb);
    }

    private Boolean teamOf(UUID id) {
        BotManager.BotData bot = BotManager.get(id);
        if (bot != null) return bot.goldTeam;
        return teams.get(id);
    }

    private static boolean isArenaDimension(ServerLevel lvl) {
        return lvl.dimension().location().getNamespace().equals(FpsArena.MODID);
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent e) {
        ProfileManager.load(e.getServer());
        ShootingRange.ensureBuilt(e.getServer());
        BotManager.clear(e.getServer());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent e) {
        BotManager.clear(e.getServer());
        ProfileManager.save();
    }

    /**
     * Auto-purges any orphaned saved bots (from older runs/chunks) and prevents natural mobs
     * from spawning inside arena dimensions.
     */
    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent e) {
        if (!(e.getLevel() instanceof ServerLevel lvl)) return;
        Entity ent = e.getEntity();
        if (ent.getTags().contains(BotManager.BOT_TAG) && !BotManager.isTrackedBot(ent.getUUID())) {
            e.setCanceled(true);
            ent.discard();
            return;
        }
        if (isArenaDimension(lvl) && ent instanceof Mob && !BotManager.isTrackedBot(ent.getUUID())) {
            e.setCanceled(true);
            ent.discard();
        }
    }

    @SubscribeEvent
    public static void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
        INSTANCE.bossBar.addPlayer(p);
        p.sendSystemMessage(Component.literal("Welcome to FPS Arena! Level " + prof.level + " (" + prof.rankTitle() + ") | $" + prof.coins + " Coins")
                .withStyle(ChatFormatting.GOLD));
        p.sendSystemMessage(Component.literal("Type /q to join the match queue! Commands: /q, /roll, /vote, /loadout, /shop, /range, /sb, /stats")
                .withStyle(ChatFormatting.YELLOW));
        ShootingRange.sendToRange(p);
        p.server.execute(() -> {
            if (!p.hasDisconnected() && !OriginHelper.hasOrigin(p.getUUID())) {
                OriginHelper.rollRandomOrigin(p, "Origin Rolled", false);
            }
        });
    }

    @SubscribeEvent
    public static void onPlayerLeave(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            INSTANCE.queue.remove(p.getUUID());
            INSTANCE.bossBar.removePlayer(p);
            OriginHelper.clearPlayer(p.getUUID());
            ProfileManager.save();
        }
    }

    public boolean toggleQueue(ServerPlayer p) {
        UUID id = p.getUUID();
        if (queue.contains(id)) {
            queue.remove(id);
            teams.remove(id);
            ShootingRange.sendToRange(p);
            p.sendSystemMessage(Component.literal("Left the match queue. You are in the Shooting Range.").withStyle(ChatFormatting.YELLOW));
            return false;
        }
        queue.add(id);
        p.sendSystemMessage(Component.literal("Joined the match queue! (" + queue.size() + " in queue)").withStyle(ChatFormatting.GREEN));
        if (phase == Phase.PLAYING || phase == Phase.COUNTDOWN) {
            assignPlayerToMatch(p);
        }
        return true;
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Pre e) {
        if (e.getEntity() instanceof ServerPlayer sp && ShootingRange.isInRange(sp)) {
            e.setNewDamage(0f);
            return;
        }
        if (INSTANCE.phase != Phase.PLAYING) {
            if (e.getEntity() instanceof ServerPlayer) {
                e.setNewDamage(0f);
            }
            return;
        }
        Entity rawAttacker = e.getSource().getEntity();
        if (rawAttacker == null && e.getSource().getDirectEntity() instanceof Projectile proj) {
            rawAttacker = proj.getOwner();
        }
        if (rawAttacker instanceof LivingEntity attacker && !attacker.getUUID().equals(e.getEntity().getUUID())) {
            if (INSTANCE.isTeammate(attacker.getUUID(), e.getEntity().getUUID())) {
                e.setNewDamage(0f);
                return;
            }
            // Clear vanilla i-frames so rapid-fire TaCZ guns & shotgun pellets always register
            e.getEntity().invulnerableTime = 0;
            if (BotManager.isBot(e.getEntity()) && e.getEntity().level() instanceof ServerLevel sl) {
                BotManager.onBotDamaged(e.getEntity(), attacker, sl);
            }
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        LivingEntity victim = e.getEntity();
        MinecraftServer server = victim.getServer();
        if (server == null) return;

        Entity rawKiller = e.getSource().getEntity();
        if (rawKiller == null && e.getSource().getDirectEntity() instanceof Projectile proj) {
            rawKiller = proj.getOwner();
        }
        LivingEntity killer = rawKiller instanceof LivingEntity le ? le : victim.getKillCredit();

        if (victim instanceof ServerPlayer vp) {
            KillstreakManager.reset(vp.getUUID());
            ProfileManager.PlayerProfile vProf = ProfileManager.get(vp.getUUID(), vp.getScoreboardName());
            vProf.deaths++;
        }
        INSTANCE.matchDeaths.merge(victim.getUUID(), 1, Integer::sum);

        if (BotManager.isBot(victim)) {
            BotManager.BotData b = BotManager.remove(victim.getUUID());
            if (b == null) return; // Already processed or orphaned
            if (INSTANCE.phase == Phase.PLAYING && killer != null && !killer.getUUID().equals(victim.getUUID())) {
                INSTANCE.handleKill(server, killer, victim);
            }
            BotManager.spawnSingleBot(server, INSTANCE.currentMap, INSTANCE.currentMode, b.goldTeam, b.difficulty);
            return;
        }

        if (INSTANCE.phase == Phase.PLAYING && killer != null && !killer.getUUID().equals(victim.getUUID())) {
            INSTANCE.handleKill(server, killer, victim);
        }
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent e) {
        if (BotManager.isBot(e.getEntity()) || e.getEntity() instanceof ServerPlayer) {
            e.getDrops().clear();
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            if (INSTANCE.queue.contains(p.getUUID()) && (INSTANCE.phase == Phase.PLAYING || INSTANCE.phase == Phase.COUNTDOWN)) {
                INSTANCE.spawnPlayerInArena(p);
            } else {
                ShootingRange.sendToRange(p);
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        INSTANCE.tick(e.getServer());
    }

    public void forceMap(MinecraftServer server, ArenaMap map, GameMode mode) {
        this.currentMap = map;
        this.currentMode = mode;
        startCountdown(server);
    }

    private void tick(MinecraftServer server) {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        List<ServerPlayer> queued = players.stream().filter(p -> queue.contains(p.getUUID())).toList();
        if (queued.isEmpty()) {
            if (phase != Phase.WAITING) {
                BotManager.clear(server);
                phase = Phase.WAITING;
            }
            updateBossBar("SPAWN & RANGE - Type /q to join the match!", BossEvent.BossBarColor.WHITE, 1f);
            return;
        }

        if (phase == Phase.WAITING) {
            startVoting(server);
            return;
        }

        phaseTicks--;
        if (phase == Phase.VOTING) {
            updateBossBar("MAP VOTE - " + (phaseTicks / 20 + 1) + "s (/vote 1-4)", BossEvent.BossBarColor.YELLOW, phaseTicks / (15f * 20f));
            if (phaseTicks <= 0) {
                VoteManager.VoteOption win = VoteManager.pickWinner();
                currentMap = win.map();
                currentMode = win.mode();
                server.getPlayerList().broadcastSystemMessage(
                        Component.literal("Vote Winner: " + win.label() + "!").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), false);
                startCountdown(server);
            }
        } else if (phase == Phase.COUNTDOWN) {
            updateBossBar("STARTING " + currentMap.displayName + " (" + currentMode.shortName + ") in " + (phaseTicks / 20 + 1) + "s",
                    BossEvent.BossBarColor.GREEN, phaseTicks / (5f * 20f));
            if (phaseTicks <= 0) {
                startPlaying(server);
            }
        } else if (phase == Phase.PLAYING) {
            BotManager.tick(server, this);
            if (currentMode == GameMode.DOMINATION && phaseTicks % 20 == 0) {
                tickDomination(server);
            }
            if (phaseTicks % 10 == 0) {
                updatePlayingHud(server);
            }
            if (phaseTicks % 20 == 0) {
                // Sweep any untracked stray mobs in the current arena
                ServerLevel arenaLvl = currentMap.level(server);
                List<Entity> stray = new ArrayList<>();
                for (Entity ent : arenaLvl.getAllEntities()) {
                    if (ent instanceof Mob && !BotManager.isTrackedBot(ent.getUUID())) {
                        stray.add(ent);
                    }
                }
                for (Entity ent : stray) ent.discard();

                int targetBots = Math.max(0, 10 - queue.size());
                if (BotManager.all().size() < targetBots) {
                    int missing = targetBots - BotManager.all().size();
                    long goldCount = queued.stream().filter(p -> isGold(p.getUUID())).count()
                            + BotManager.all().stream().filter(b -> b.goldTeam).count();
                    long redCount = queued.size() + BotManager.all().size() - goldCount;
                    for (int i = 0; i < missing; i++) {
                        boolean spawnGold = goldCount <= redCount;
                        if (spawnGold) goldCount++; else redCount++;
                        BotManager.spawnSingleBot(server, currentMap, currentMode, spawnGold, BotManager.Difficulty.NORMAL);
                    }
                }
                for (ServerPlayer p : players) {
                    updateSidebarScoreboard(p);
                }
            }
            for (ServerPlayer p : queued) {
                if (p.getY() < currentMap.voidY) {
                    spawnPlayerInArena(p);
                }
            }
            if (phaseTicks <= 0) {
                endMatch(server, "Time Limit Reached!");
            }
        } else if (phase == Phase.ENDING) {
            updateBossBar("MATCH OVER - Next vote in " + (phaseTicks / 20 + 1) + "s", BossEvent.BossBarColor.PURPLE, phaseTicks / (5f * 20f));
            if (phaseTicks <= 0) {
                startVoting(server);
            }
        }
    }

    private void startVoting(MinecraftServer server) {
        BotManager.clear(server);
        phase = Phase.VOTING;
        phaseTicks = 15 * 20;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            ShootingRange.sendToRange(p);
        }
        VoteManager.startVote(server);
    }

    private void startCountdown(MinecraftServer server) {
        BotManager.clear(server);
        KillstreakManager.resetAll();
        goldScore = 0;
        redScore = 0;
        matchKills.clear();
        matchDeaths.clear();
        gunGameTier.clear();
        domOwners.clear();
        teams.clear();

        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers().stream()
                .filter(p -> queue.contains(p.getUUID())).toList());
        Collections.shuffle(players);
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer sp = players.get(i);
            teams.put(sp.getUUID(), i % 2 == 0);
            OriginHelper.rollRandomOrigin(sp, "Match Origin", true);
            spawnPlayerInArena(sp);
        }
        phase = Phase.COUNTDOWN;
        phaseTicks = 5 * 20;
    }

    private void startPlaying(MinecraftServer server) {
        BotManager.clear(server);
        phase = Phase.PLAYING;
        phaseTicks = currentMode.durationSeconds * 20;
        int neededBots = Math.max(0, 10 - queue.size());
        long goldCount = teams.values().stream().filter(b -> b).count();
        long redCount = teams.size() - goldCount;
        for (int i = 0; i < neededBots; i++) {
            boolean spawnGold = goldCount <= redCount;
            if (spawnGold) goldCount++; else redCount++;
            BotManager.spawnSingleBot(server, currentMap, currentMode, spawnGold, BotManager.Difficulty.NORMAL);
        }
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("MATCH STARTED: " + currentMode.displayName + " on " + currentMap.displayName + "! " + currentMode.description)
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
    }

    private void handleKill(MinecraftServer server, LivingEntity killer, LivingEntity victim) {
        Boolean killerGold = teamOf(killer.getUUID());
        int kCount = matchKills.merge(killer.getUUID(), 1, Integer::sum);

        if (currentMode == GameMode.TDM && killerGold != null) {
            if (killerGold) goldScore++;
            else redScore++;
            if (goldScore >= currentMode.scoreLimit || redScore >= currentMode.scoreLimit) {
                endMatch(server, (goldScore > redScore ? "GOLD TEAM" : "RED TEAM") + " WINS!");
            }
        } else if (currentMode == GameMode.FFA) {
            if (kCount >= currentMode.scoreLimit) {
                endMatch(server, displayName(killer) + " WINS FFA!");
            }
        } else if (currentMode == GameMode.GUN_GAME && killer instanceof ServerPlayer kp) {
            int nextTier = gunGameTier.merge(kp.getUUID(), 1, Integer::sum);
            if (nextTier >= TaczHelper.GUN_GAME_LADDER.size()) {
                endMatch(server, kp.getScoreboardName() + " WINS GUN GAME!");
            } else {
                String gunId = TaczHelper.GUN_GAME_LADDER.get(nextTier);
                kp.getInventory().setItem(0, TaczHelper.createGun(gunId, 30));
                kp.sendSystemMessage(Component.literal("Gun Game Tier " + (nextTier + 1) + "/20: " + gunId).withStyle(ChatFormatting.AQUA));
                OriginHelper.rollRandomOrigin(kp, "Gun Game Origin", true);
            }
        } else if (currentMode == GameMode.GUN_GAME && killer instanceof Mob botKiller && BotManager.isBot(botKiller)) {
            int nextTier = BotManager.advanceBotGunGame(botKiller, currentMode);
            if (nextTier >= TaczHelper.GUN_GAME_LADDER.size()) {
                endMatch(server, displayName(botKiller) + " WINS GUN GAME!");
            }
        }

        if (killer instanceof ServerPlayer kp) {
            ProfileManager.PlayerProfile prof = ProfileManager.get(kp.getUUID(), kp.getScoreboardName());
            prof.kills++;
            prof.coins += 25;
            boolean leveled = ProfileManager.addXp(prof, 50);
            int streak = KillstreakManager.onKill(kp, server, this);
            kp.sendSystemMessage(Component.literal("+50 XP  +$25  |  Streak: " + streak).withStyle(ChatFormatting.GREEN));
            if (leveled) {
                kp.sendSystemMessage(Component.literal("LEVEL UP! You are now Level " + prof.level + " (" + prof.rankTitle() + ")! +$100")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
                kp.level().playSound(null, kp.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1f, 1f);
            }
        }

        if (killer instanceof ServerPlayer || victim instanceof ServerPlayer) {
            server.getPlayerList().broadcastSystemMessage(
                    Component.literal("☠ " + displayName(killer)).withStyle(ChatFormatting.YELLOW)
                            .append(Component.literal(" eliminated ").withStyle(ChatFormatting.GRAY))
                            .append(Component.literal(displayName(victim)).withStyle(ChatFormatting.RED)), false);
        }
    }

    private static String displayName(LivingEntity e) {
        if (e instanceof ServerPlayer sp) return sp.getScoreboardName();
        BotManager.BotData b = BotManager.get(e.getUUID());
        return b != null ? b.name : e.getDisplayName().getString();
    }

    private void tickDomination(MinecraftServer server) {
        ServerLevel lvl = currentMap.level(server);
        for (ArenaMap.DomZone z : currentMap.domZones) {
            int goldNear = 0, redNear = 0;
            for (ServerPlayer p : lvl.players()) {
                if (!p.isAlive() || p.isSpectator()) continue;
                if (p.position().distanceTo(z.vec()) <= z.radius()) {
                    if (isGold(p.getUUID())) goldNear++;
                    else redNear++;
                }
            }
            for (BotManager.BotData b : BotManager.all()) {
                Entity e = lvl.getEntity(b.entityId);
                if (e != null && e.isAlive() && e.position().distanceTo(z.vec()) <= z.radius()) {
                    if (b.goldTeam) goldNear++;
                    else redNear++;
                }
            }
            int prev = domOwners.getOrDefault(z.label(), 0);
            if (goldNear > redNear && prev != 1) {
                domOwners.put(z.label(), 1);
                server.getPlayerList().broadcastSystemMessage(
                        Component.literal("Zone " + z.label() + " captured by GOLD TEAM!").withStyle(ChatFormatting.GOLD), false);
            } else if (redNear > goldNear && prev != -1) {
                domOwners.put(z.label(), -1);
                server.getPlayerList().broadcastSystemMessage(
                        Component.literal("Zone " + z.label() + " captured by RED TEAM!").withStyle(ChatFormatting.RED), false);
            }
            int owner = domOwners.getOrDefault(z.label(), 0);
            if (owner == 1) goldScore++;
            else if (owner == -1) redScore++;

            Vector3f color = owner == 1 ? new Vector3f(1f, 0.84f, 0f)
                    : (owner == -1 ? new Vector3f(1f, 0.15f, 0.15f) : new Vector3f(0.9f, 0.9f, 0.9f));
            lvl.sendParticles(new DustParticleOptions(color, 1.5f), z.x(), z.y() + 1.2, z.z(), 8, z.radius() * 0.4, 0.3, z.radius() * 0.4, 0);
        }
        if (goldScore >= currentMode.scoreLimit || redScore >= currentMode.scoreLimit) {
            endMatch(server, (goldScore > redScore ? "GOLD TEAM" : "RED TEAM") + " WINS DOMINATION!");
        }
    }

    private void endMatch(MinecraftServer server, String reason) {
        phase = Phase.ENDING;
        phaseTicks = 5 * 20;
        BotManager.clear(server);
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("══════ " + reason + " ══════").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        broadcastMatchStandings(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!queue.contains(p.getUUID())) continue;
            boolean won = !currentMode.teamBased ? matchKills.getOrDefault(p.getUUID(), 0) > 0
                    : (isGold(p.getUUID()) ? goldScore >= redScore : redScore >= goldScore);
            if (won) {
                ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
                prof.wins++;
                prof.coins += 100;
                ProfileManager.addXp(prof, 150);
                p.sendSystemMessage(Component.literal("Victory Bonus: +150 XP & +$100 Coins!").withStyle(ChatFormatting.GREEN));
            }
        }
        ProfileManager.save();
    }

    private void assignPlayerToMatch(ServerPlayer p) {
        if (!teams.containsKey(p.getUUID())) {
            long golds = teams.values().stream().filter(b -> b).count();
            long reds = teams.size() - golds;
            teams.put(p.getUUID(), golds <= reds);
            OriginHelper.rollRandomOrigin(p, "Match Origin", true);
        }
        spawnPlayerInArena(p);
    }

    public void spawnPlayerInArena(ServerPlayer p) {
        ServerLevel lvl = currentMap.level(p.server);
        boolean gold = isGold(p.getUUID());
        ArenaMap.SpawnPoint sp = currentMode.teamBased ? (gold ? currentMap.redSpawn : currentMap.blueSpawn)
                : currentMap.ffaSpawns.get(RNG.nextInt(currentMap.ffaSpawns.size()));
        p.setGameMode(GameType.ADVENTURE);
        p.teleportTo(lvl, sp.x(), sp.y(), sp.z(), sp.yaw(), 0f);
        p.setHealth(p.getMaxHealth());

        ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
        if (currentMode == GameMode.GUN_GAME) {
            int tier = gunGameTier.getOrDefault(p.getUUID(), 0);
            p.getInventory().clearContent();
            p.getInventory().setItem(0, TaczHelper.createGun(TaczHelper.GUN_GAME_LADDER.get(Math.min(tier, 19)), 30));
            p.getInventory().setItem(3, new ItemStack(Items.ENDER_PEARL, 8));
            p.getInventory().setItem(7, TaczHelper.createAllTypeCreativeAmmoBox());
        } else {
            ProfileManager.LoadoutSlot slot = prof.loadouts.get(Math.min(prof.activeSlot, prof.loadouts.size() - 1));
            ShopCatalog.giveLoadout(p, slot, gold, currentMode.teamBased);
        }
    }

    private void updatePlayingHud(MinecraftServer server) {
        int sec = Math.max(0, phaseTicks / 20);
        String timeStr = String.format("%d:%02d", sec / 60, sec % 60);
        String scoreStr = currentMode.teamBased
                ? ("GOLD " + goldScore + " - " + redScore + " RED")
                : ("Limit: " + currentMode.scoreLimit + " kills");
        updateBossBar(currentMode.shortName + " | " + currentMap.displayName + " | " + scoreStr + " | " + timeStr,
                BossEvent.BossBarColor.BLUE, Math.max(0f, Math.min(1f, phaseTicks / (float) (currentMode.durationSeconds * 20))));

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            int kills = matchKills.getOrDefault(p.getUUID(), 0);
            int streak = KillstreakManager.get(p.getUUID());
            p.displayClientMessage(Component.literal("Kills: " + kills + "  |  Streak: " + streak + "  |  " + scoreStr)
                    .withStyle(ChatFormatting.YELLOW), true);
        }
    }

    private void updateBossBar(String title, BossEvent.BossBarColor color, float progress) {
        bossBar.setName(Component.literal(title));
        bossBar.setColor(color);
        bossBar.setProgress(Math.max(0f, Math.min(1f, progress)));
    }

    public void broadcastMatchStandings(MinecraftServer server) {
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("  Player  |  Kills / Deaths (K/D)").withStyle(ChatFormatting.AQUA), false);
        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
        players.sort(Comparator.comparingInt((ServerPlayer p) -> matchKills.getOrDefault(p.getUUID(), 0)).reversed());
        for (ServerPlayer p : players) {
            int k = matchKills.getOrDefault(p.getUUID(), 0);
            int d = matchDeaths.getOrDefault(p.getUUID(), 0);
            double kd = d == 0 ? k : Math.round((k * 100.0) / d) / 100.0;
            ChatFormatting c = !currentMode.teamBased ? ChatFormatting.YELLOW : (isGold(p.getUUID()) ? ChatFormatting.GOLD : ChatFormatting.RED);
            server.getPlayerList().broadcastSystemMessage(
                    Component.literal("  " + p.getScoreboardName()).withStyle(c)
                            .append(Component.literal("  -  " + k + " / " + d + " (" + kd + " K/D)").withStyle(ChatFormatting.WHITE)), false);
        }
    }

    private void updateSidebarScoreboard(ServerPlayer p) {
        Scoreboard sb = p.getScoreboard();
        Objective obj = sb.getObjective("fpsarena_hud");
        if (obj != null) {
            sb.removeObjective(obj);
        }
        obj = sb.addObjective("fpsarena_hud", ObjectiveCriteria.DUMMY,
                Component.literal("FPS ARENA").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                ObjectiveCriteria.RenderType.INTEGER, true, null);
        sb.setDisplayObjective(DisplaySlot.SIDEBAR, obj);

        int sec = Math.max(0, phaseTicks / 20);
        String timeStr = String.format("%d:%02d", sec / 60, sec % 60);
        int k = matchKills.getOrDefault(p.getUUID(), 0);
        int d = matchDeaths.getOrDefault(p.getUUID(), 0);
        double kd = d == 0 ? k : Math.round((k * 100.0) / d) / 100.0;
        int streak = KillstreakManager.get(p.getUUID());
        ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());

        List<String> lines = new ArrayList<>();
        lines.add("§7Mode: §e" + currentMode.shortName + " §7| §b" + currentMap.displayName);
        lines.add("§7Time: §f" + timeStr);
        lines.add("§1 ");
        if (currentMode.teamBased) {
            lines.add("§6Gold: §f" + goldScore + "  §cRed: §f" + redScore);
        } else {
            lines.add("§eTarget: §f" + currentMode.scoreLimit + " kills");
        }
        lines.add("§2 ");
        lines.add("§aKills: §f" + k + "  §cDeaths: §f" + d);
        lines.add("§eK/D: §f" + kd + "  §6Streak: §f" + streak);
        if (OriginHelper.isAvailable()) {
            lines.add("§dOrigin: §f" + OriginHelper.getCurrentName(p.getUUID()));
        }
        lines.add("§3 ");
        lines.add("§7Lvl §b" + prof.level + " §7| §a$" + prof.coins);

        int score = lines.size();
        for (String line : lines) {
            sb.getOrCreatePlayerScore(ScoreHolder.forNameOnly(line), obj).set(score--);
        }
    }
}
