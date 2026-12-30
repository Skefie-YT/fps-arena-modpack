package com.fpsarena.command;

import com.fpsarena.FpsArena;
import com.fpsarena.arena.ArenaMap;
import com.fpsarena.bot.BotManager;
import com.fpsarena.game.GameMode;
import com.fpsarena.game.MatchManager;
import com.fpsarena.game.VoteManager;
import com.fpsarena.loadout.ShopCatalog;
import com.fpsarena.origins.OriginHelper;
import com.fpsarena.profile.ProfileManager;
import com.fpsarena.range.ShootingRange;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = FpsArena.MODID)
public final class ArenaCommands {
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent e) {
        var d = e.getDispatcher();

        // /vote [1-4]
        d.register(Commands.literal("vote")
                .executes(ctx -> {
                    VoteManager.broadcastVoteMenu(ctx.getSource().getServer());
                    return 1;
                })
                .then(Commands.argument("choice", IntegerArgumentType.integer(1, 4))
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            VoteManager.castVote(p, IntegerArgumentType.getInteger(ctx, "choice"));
                            return 1;
                        })));

        // /loadout [slot 1-5] | set <primary|secondary|perk> <id>
        d.register(Commands.literal("loadout")
                .executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
                    p.sendSystemMessage(Component.literal("═══ YOUR LOADOUTS (Active: #" + (prof.activeSlot + 1) + ") ═══").withStyle(ChatFormatting.GOLD));
                    for (int i = 0; i < prof.loadouts.size(); i++) {
                        var s = prof.loadouts.get(i);
                        int num = i + 1;
                        p.sendSystemMessage(Component.literal("[" + num + "] " + s.name + ": " + s.primary + " | " + s.secondary + " | Perk: " + s.perk)
                                .withStyle(i == prof.activeSlot ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                                .withStyle(st -> st.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/loadout " + num))));
                    }
                    p.sendSystemMessage(Component.literal("Tip: Press L for Loadout GUI or /loadout set <primary|secondary|perk> <id>").withStyle(ChatFormatting.DARK_GRAY));
                    return 1;
                })
                .then(Commands.argument("slot", IntegerArgumentType.integer(1, 5))
                        .executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            int slot = IntegerArgumentType.getInteger(ctx, "slot") - 1;
                            ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
                            prof.activeSlot = slot;
                            ProfileManager.save();
                            MatchManager.INSTANCE.spawnPlayerInArena(p);
                            p.sendSystemMessage(Component.literal("Equipped Loadout #" + (slot + 1) + "!").withStyle(ChatFormatting.GREEN));
                            return 1;
                        }))
                .then(Commands.literal("set")
                        .then(Commands.argument("field", StringArgumentType.word())
                                .then(Commands.argument("id", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String field = StringArgumentType.getString(ctx, "field").toLowerCase();
                                            String id = StringArgumentType.getString(ctx, "id");
                                            ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
                                            if (!prof.unlocked.contains(id)) {
                                                p.sendSystemMessage(Component.literal("You haven't unlocked " + id + " yet! Use /shop buy " + id).withStyle(ChatFormatting.RED));
                                                return 0;
                                            }
                                            var slot = prof.loadouts.get(prof.activeSlot);
                                            switch (field) {
                                                case "primary" -> slot.primary = id;
                                                case "secondary" -> slot.secondary = id;
                                                case "perk" -> slot.perk = id;
                                                case "optic" -> slot.optic = id;
                                                case "muzzle" -> slot.muzzle = id;
                                                default -> {
                                                    p.sendSystemMessage(Component.literal("Unknown field: primary, secondary, perk, optic, muzzle").withStyle(ChatFormatting.RED));
                                                    return 0;
                                                }
                                            }
                                            ProfileManager.save();
                                            MatchManager.INSTANCE.spawnPlayerInArena(p);
                                            p.sendSystemMessage(Component.literal("Updated " + field + " to " + id + "!").withStyle(ChatFormatting.GREEN));
                                            return 1;
                                        })))));

        // /shop [buy <id>]
        d.register(Commands.literal("shop")
                .executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
                    p.sendSystemMessage(Component.literal("═══ WEAPON & PERK SHOP (Coins: $" + prof.coins + " | Lvl " + prof.level + ") ═══").withStyle(ChatFormatting.GOLD));
                    for (ShopCatalog.ShopItem item : ShopCatalog.ITEMS) {
                        boolean owned = prof.unlocked.contains(item.id());
                        String status = owned ? "[OWNED]" : ("$" + item.price() + " (Lvl " + item.minLevel() + ")");
                        p.sendSystemMessage(Component.literal("  " + item.name() + " (" + item.id() + ") - " + status)
                                .withStyle(owned ? ChatFormatting.GREEN : ChatFormatting.YELLOW)
                                .withStyle(st -> st.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/shop buy " + item.id()))));
                    }
                    return 1;
                })
                .then(Commands.literal("buy")
                        .then(Commands.argument("id", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
                                    ShopCatalog.buy(p, prof, StringArgumentType.getString(ctx, "id"));
                                    return 1;
                                }))));

        // /stats
        d.register(Commands.literal("stats").executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
            p.sendSystemMessage(Component.literal("═══ STATS: " + p.getScoreboardName() + " ═══").withStyle(ChatFormatting.AQUA));
            p.sendSystemMessage(Component.literal("  Rank: " + prof.rankTitle() + " (Level " + prof.level + ", XP " + prof.xp + "/" + ProfileManager.xpForNext(prof.level) + ")").withStyle(ChatFormatting.WHITE));
            p.sendSystemMessage(Component.literal("  Coins: $" + prof.coins + " | Kills: " + prof.kills + " | Deaths: " + prof.deaths + " | K/D: " + prof.kd() + " | Wins: " + prof.wins).withStyle(ChatFormatting.GREEN));
            return 1;
        }));

        // /top
        d.register(Commands.literal("top").executes(ctx -> {
            ctx.getSource().sendSystemMessage(Component.literal("═══ TOP PLAYERS (KILLS) ═══").withStyle(ChatFormatting.GOLD));
            int rank = 1;
            for (ProfileManager.PlayerProfile prof : ProfileManager.topKills(10)) {
                ctx.getSource().sendSystemMessage(Component.literal("  #" + (rank++) + " " + prof.lastName + " - " + prof.kills + " kills (Lvl " + prof.level + ", " + prof.wins + " wins)")
                        .withStyle(ChatFormatting.YELLOW));
            }
            return 1;
        }));

        // /q & /queue (join or leave match queue)
        d.register(Commands.literal("q").executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            MatchManager.INSTANCE.toggleQueue(p);
            return 1;
        }));
        d.register(Commands.literal("queue").executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            MatchManager.INSTANCE.toggleQueue(p);
            return 1;
        }));

        // /sb (match scoreboard)
        d.register(Commands.literal("sb").executes(ctx -> {
            MatchManager.INSTANCE.broadcastMatchStandings(ctx.getSource().getServer());
            return 1;
        }));

        // /roll & /reroll (roll a random Origin)
        for (String alias : new String[]{"roll", "reroll"}) {
            d.register(Commands.literal(alias).executes(ctx -> {
                ServerPlayer p = ctx.getSource().getPlayerOrException();
                boolean inActiveMatch = MatchManager.INSTANCE.phase() == MatchManager.Phase.PLAYING
                        && !ShootingRange.isInRange(p);
                if (inActiveMatch && MatchManager.INSTANCE.currentMode() == GameMode.GUN_GAME) {
                    p.sendSystemMessage(Component.literal("In Gun Game, you automatically get a new Origin on every gun level-up!")
                            .withStyle(ChatFormatting.YELLOW));
                    return 0;
                }
                OriginHelper.tryManualRoll(p, inActiveMatch);
                return 1;
            }));
        }

        // /range & /spawn (teleport to shooting range)
        d.register(Commands.literal("range").executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            ShootingRange.sendToRange(p);
            p.sendSystemMessage(Component.literal("Teleported to Spawn & Shooting Range! Use /play to return to the match.").withStyle(ChatFormatting.GREEN));
            return 1;
        }));
        d.register(Commands.literal("spawn").executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            ShootingRange.sendToRange(p);
            p.sendSystemMessage(Component.literal("Teleported to Spawn & Shooting Range! Use /play to return to the match.").withStyle(ChatFormatting.GREEN));
            return 1;
        }));
        d.register(Commands.literal("play").executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            MatchManager.INSTANCE.spawnPlayerInArena(p);
            p.sendSystemMessage(Component.literal("Joined the active match!").withStyle(ChatFormatting.GREEN));
            return 1;
        }));

        // /bot add <n> [diff] | clear
        d.register(Commands.literal("bot")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("add")
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 20))
                                .executes(ctx -> {
                                    int n = IntegerArgumentType.getInteger(ctx, "count");
                                    BotManager.spawnBots(ctx.getSource().getServer(), MatchManager.INSTANCE.currentMap(), MatchManager.INSTANCE.currentMode(), n, BotManager.Difficulty.NORMAL);
                                    ctx.getSource().sendSuccess(() -> Component.literal("Spawned " + n + " tactical bots."), true);
                                    return 1;
                                })
                                .then(Commands.argument("difficulty", StringArgumentType.word())
                                        .executes(ctx -> {
                                            int n = IntegerArgumentType.getInteger(ctx, "count");
                                            String diffStr = StringArgumentType.getString(ctx, "difficulty").toUpperCase();
                                            BotManager.Difficulty diff = BotManager.Difficulty.valueOf(diffStr);
                                            BotManager.spawnBots(ctx.getSource().getServer(), MatchManager.INSTANCE.currentMap(), MatchManager.INSTANCE.currentMode(), n, diff);
                                            ctx.getSource().sendSuccess(() -> Component.literal("Spawned " + n + " " + diff + " bots."), true);
                                            return 1;
                                        }))))
                .then(Commands.literal("clear").executes(ctx -> {
                    BotManager.clear(ctx.getSource().getServer());
                    ctx.getSource().sendSuccess(() -> Component.literal("Cleared all bots."), true);
                    return 1;
                })));

        // /arena map <mapId> <mode>
        d.register(Commands.literal("arena")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("map")
                        .then(Commands.argument("mapId", StringArgumentType.word())
                                .then(Commands.argument("mode", StringArgumentType.word())
                                        .executes(ctx -> {
                                            ArenaMap map = ArenaMap.get(StringArgumentType.getString(ctx, "mapId"));
                                            GameMode mode = GameMode.byName(StringArgumentType.getString(ctx, "mode"));
                                            MatchManager.INSTANCE.forceMap(ctx.getSource().getServer(), map, mode);
                                            ctx.getSource().sendSuccess(() -> Component.literal("Forced map " + map.displayName + " (" + mode.displayName + ")"), true);
                                            return 1;
                                        })))));
    }
}
