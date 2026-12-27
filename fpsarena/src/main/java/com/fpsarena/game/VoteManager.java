package com.fpsarena.game;

import com.fpsarena.arena.ArenaMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

public final class VoteManager {
    public record VoteOption(ArenaMap map, GameMode mode) {
        public String label() {
            return map.displayName + " (" + mode.displayName + ")";
        }
    }

    private static final List<VoteOption> OPTIONS = new ArrayList<>();
    private static final Map<UUID, Integer> VOTES = new HashMap<>();

    public static void startVote(MinecraftServer server) {
        OPTIONS.clear();
        VOTES.clear();
        List<ArenaMap> maps = new ArrayList<>(ArenaMap.all());
        Collections.shuffle(maps);
        List<GameMode> modes = new ArrayList<>(List.of(GameMode.values()));
        Collections.shuffle(modes);

        for (int i = 0; i < 4; i++) {
            OPTIONS.add(new VoteOption(maps.get(i % maps.size()), modes.get(i % modes.size())));
        }

        broadcastVoteMenu(server);
    }

    public static void broadcastVoteMenu(MinecraftServer server) {
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("══════ MAP & MODE VOTE (15s) ══════").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        for (int i = 0; i < OPTIONS.size(); i++) {
            VoteOption opt = OPTIONS.get(i);
            int num = i + 1;
            MutableComponent line = Component.literal("  [" + num + "] ").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD)
                    .append(Component.literal(opt.label()).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal("  (" + countVotes(i) + " votes)").withStyle(ChatFormatting.GRAY))
                    .withStyle(s -> s
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/vote " + num))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Click to vote for " + opt.label()))));
            server.getPlayerList().broadcastSystemMessage(line, false);
        }
    }

    public static boolean castVote(ServerPlayer p, int choiceOneBased) {
        int idx = choiceOneBased - 1;
        if (idx < 0 || idx >= OPTIONS.size()) {
            p.sendSystemMessage(Component.literal("Invalid vote! Use /vote 1-4.").withStyle(ChatFormatting.RED));
            return false;
        }
        VOTES.put(p.getUUID(), idx);
        p.sendSystemMessage(Component.literal("Voted for " + OPTIONS.get(idx).label() + "!").withStyle(ChatFormatting.GREEN));
        return true;
    }

    public static int countVotes(int idx) {
        int c = 0;
        for (int v : VOTES.values()) {
            if (v == idx) c++;
        }
        return c;
    }

    public static VoteOption pickWinner() {
        if (OPTIONS.isEmpty()) {
            return new VoteOption(ArenaMap.get("cirrus_park"), GameMode.TDM);
        }
        int bestIdx = 0;
        int bestVotes = -1;
        for (int i = 0; i < OPTIONS.size(); i++) {
            int c = countVotes(i);
            if (c > bestVotes) {
                bestVotes = c;
                bestIdx = i;
            }
        }
        return OPTIONS.get(bestIdx);
    }

    public static List<VoteOption> options() {
        return List.copyOf(OPTIONS);
    }
}
