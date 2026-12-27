package com.fpsarena.range;

import com.fpsarena.loadout.ShopCatalog;
import com.fpsarena.profile.ProfileManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;

public final class ShootingRange {
    public static final int FLOOR_Y = 120;
    public static final double SPAWN_X = 0.5;
    public static final double SPAWN_Y = FLOOR_Y + 1.0;
    public static final double SPAWN_Z = -3.5;

    private static boolean built = false;

    public static void ensureBuilt(MinecraftServer server) {
        if (built) return;
        built = true;
        ServerLevel lvl = server.overworld();

        // Main spawn + 55m firing range platform: x in [-10, 10], z in [-8, 55]
        for (int x = -10; x <= 10; x++) {
            for (int z = -8; z <= 55; z++) {
                // Clear air above
                for (int y = FLOOR_Y + 1; y <= FLOOR_Y + 6; y++) {
                    lvl.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                }
                Block floor = Blocks.SMOOTH_STONE;
                if (z == 2) floor = Blocks.YELLOW_CONCRETE; // Firing line
                else if (z == 10 || z == 20 || z == 35 || z == 50) floor = Blocks.RED_CONCRETE; // Distance markers
                else if (Math.abs(x) == 10 || z == -8 || z == 55) floor = Blocks.POLISHED_DEEPSLATE;
                lvl.setBlock(new BlockPos(x, FLOOR_Y, z), floor.defaultBlockState(), 2);

                // Side walls & backstop
                if (Math.abs(x) == 10 || z == -8 || z == 55) {
                    int wallH = (z == 55) ? 5 : 3;
                    for (int dy = 1; dy <= wallH; dy++) {
                        Block wall = (dy == wallH) ? Blocks.SEA_LANTERN : Blocks.STONE_BRICKS;
                        lvl.setBlock(new BlockPos(x, FLOOR_Y + dy, z), wall.defaultBlockState(), 2);
                    }
                }
            }
        }

        // Low barrier in front of firing line (z = 2) with gaps
        for (int x = -9; x <= 9; x++) {
            if (x % 4 == 0) continue;
            lvl.setBlock(new BlockPos(x, FLOOR_Y + 1, 2), Blocks.STONE_BRICK_SLAB.defaultBlockState(), 2);
        }

        // Place TaCZ Targets at 10m, 20m, 35m, 50m
        int[] distances = {10, 20, 35, 50};
        int[] lanes = {-6, -2, 2, 6};
        for (int z : distances) {
            for (int x : lanes) {
                placeTaczTarget(lvl, new BlockPos(x, FLOOR_Y + 1, z));
            }
        }

        lvl.setDefaultSpawnPos(new BlockPos(0, FLOOR_Y + 1, -3), 0f);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void placeTaczTarget(ServerLevel lvl, BlockPos lowerPos) {
        Block targetBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("tacz", "target"));
        if (targetBlock == Blocks.AIR) return;

        BlockState lower = targetBlock.defaultBlockState();
        BlockState upper = targetBlock.defaultBlockState();

        for (Property<?> prop : lower.getProperties()) {
            if (prop.getName().equals("facing") && prop.getPossibleValues().contains(Direction.SOUTH)) {
                lower = lower.setValue((Property) prop, Direction.SOUTH);
                upper = upper.setValue((Property) prop, Direction.SOUTH);
            } else if (prop == BlockStateProperties.DOUBLE_BLOCK_HALF) {
                lower = lower.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER);
                upper = upper.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
            } else if (prop.getName().equals("stand") && prop.getPossibleValues().contains(Boolean.TRUE)) {
                lower = lower.setValue((Property) prop, Boolean.TRUE);
                upper = upper.setValue((Property) prop, Boolean.TRUE);
            }
        }

        lvl.setBlock(lowerPos, lower, 2);
        lvl.setBlock(lowerPos.above(), upper, 2);
    }

    public static boolean isInRange(ServerPlayer p) {
        return p.serverLevel() == p.server.overworld() && p.getY() >= FLOOR_Y - 2;
    }

    public static void sendToRange(ServerPlayer p) {
        ensureBuilt(p.server);
        p.setGameMode(GameType.ADVENTURE);
        p.teleportTo(p.server.overworld(), SPAWN_X, SPAWN_Y, SPAWN_Z, 0f, 0f);
        p.setHealth(p.getMaxHealth());
        ProfileManager.PlayerProfile prof = ProfileManager.get(p.getUUID(), p.getScoreboardName());
        var slot = prof.loadouts.get(Math.min(prof.activeSlot, prof.loadouts.size() - 1));
        ShopCatalog.giveLoadout(p, slot, true, false);
    }
}
