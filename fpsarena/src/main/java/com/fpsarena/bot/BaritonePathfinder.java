package com.fpsarena.bot;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Baritone-inspired server-side 3D A* parkour & tactical pathfinding engine.
 * Supports:
 * - Cardinal & corner-safe diagonal walking
 * - Step-ups & high-jump ascents
 * - Safe drop-downs (scaling with Origin featherfall/flight)
 * - 1-3 block sprint-jump parkour across gaps/ledges
 * - Ladder & Origin wall-climbing (Arachnid, Inchling, Tiny, Windwalker)
 * - Aerial hop-overs (Elytrian, Hiveling, Breeze, Air Mage, Windwalker, Sword Immortal)
 * - Cover-hugging tactical cost weighting, cover-seeking, and flanking waypoints
 */
public final class BaritonePathfinder {

    public enum MoveType {
        WALK,
        ASCEND,
        DESCEND,
        PARKOUR,
        CLIMB,
        FLY_HOP
    }

    public record Waypoint(BlockPos pos, MoveType move) {
        public Vec3 center() {
            return new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        }
    }

    public record Capabilities(
            int maxJumpHeight,
            int maxSafeFall,
            boolean canParkour,
            boolean canWallClimb,
            boolean canFlyHop,
            boolean smallBody,
            double speedMultiplier
    ) {
        public static final Capabilities DEFAULT = new Capabilities(1, 5, true, false, false, false, 1.0);
    }

    private static final class Node implements Comparable<Node> {
        final int x, y, z;
        final long key;
        final MoveType move;
        Node parent;
        double g;
        double f;

        Node(int x, int y, int z, MoveType move, Node parent, double g, double h) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.key = BlockPos.asLong(x, y, z);
            this.move = move;
            this.parent = parent;
            this.g = g;
            this.f = g + h * 1.08; // Slight weighted A* for fast long-range convergence
        }

        @Override
        public int compareTo(Node o) {
            return Double.compare(this.f, o.f);
        }
    }

    private static final int[][] CARDINAL = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] DIAGONAL = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final int MAX_EXPANSIONS = 1400;

    private BaritonePathfinder() {}

    /**
     * Computes a full 3D Baritone-style path from startPos to goalPos.
     * If the exact goal is unreachable within budget, returns the best partial path closest to the goal.
     */
    public static List<Waypoint> computePath(ServerLevel lvl, BlockPos startPos, BlockPos goalPos,
                                             Capabilities cap, double voidY, Set<Long> occupiedByAllies) {
        BlockPos start = snapToStandable(lvl, startPos, cap);
        BlockPos goal = snapToStandable(lvl, goalPos, cap);
        if (start.equals(goal)) {
            return List.of(new Waypoint(goal, MoveType.WALK));
        }

        PriorityQueue<Node> open = new PriorityQueue<>();
        Map<Long, Double> bestG = new HashMap<>(512);
        Set<Long> closed = new HashSet<>(512);

        Node root = new Node(start.getX(), start.getY(), start.getZ(), MoveType.WALK, null, 0.0, heuristic(start.getX(), start.getY(), start.getZ(), goal));
        open.add(root);
        bestG.put(root.key, 0.0);

        Node bestSoFar = root;
        double bestH = heuristic(start.getX(), start.getY(), start.getZ(), goal);
        int expansions = 0;

        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        while (!open.isEmpty() && expansions < MAX_EXPANSIONS) {
            Node cur = open.poll();
            if (!closed.add(cur.key)) continue;
            expansions++;

            double hCur = heuristic(cur.x, cur.y, cur.z, goal);
            if (hCur < bestH) {
                bestH = hCur;
                bestSoFar = cur;
            }
            if (Math.abs(cur.x - goal.getX()) <= 1 && Math.abs(cur.z - goal.getZ()) <= 1 && Math.abs(cur.y - goal.getY()) <= 1) {
                return reconstruct(cur);
            }

            // 1. Cardinal moves: WALK, ASCEND, DESCEND, PARKOUR (gap jumps 2..4 blocks), FLY_HOP
            for (int[] d : CARDINAL) {
                int nx = cur.x + d[0];
                int nz = cur.z + d[1];

                // Flat walk
                if (canStandAt(lvl, nx, cur.y, nz, cap, voidY, m)) {
                    double cost = 1.0 + tacticalPenalty(lvl, nx, cur.y, nz, occupiedByAllies, m);
                    offer(open, bestG, closed, cur, nx, cur.y, nz, MoveType.WALK, cur.g + cost, goal);
                } else {
                    // Ascend 1..maxJumpHeight
                    boolean ascended = false;
                    for (int up = 1; up <= cap.maxJumpHeight(); up++) {
                        int ny = cur.y + up;
                        if (hasHeadroom(lvl, cur.x, cur.y + 1, cur.z, up + (cap.smallBody() ? 0 : 1), m)
                                && canStandAt(lvl, nx, ny, nz, cap, voidY, m)) {
                            double cost = 1.35 + up * 0.45 + tacticalPenalty(lvl, nx, ny, nz, occupiedByAllies, m);
                            offer(open, bestG, closed, cur, nx, ny, nz, MoveType.ASCEND, cur.g + cost, goal);
                            ascended = true;
                            break;
                        }
                    }

                    // Fly-hop over tall walls/barricades (for airborne Origins)
                    if (!ascended && cap.canFlyHop()) {
                        for (int up = cap.maxJumpHeight() + 1; up <= 4; up++) {
                            int ny = cur.y + up;
                            if (hasHeadroom(lvl, cur.x, cur.y + 1, cur.z, up + 1, m)
                                    && canStandAt(lvl, nx, ny, nz, cap, voidY, m)) {
                                double cost = 2.0 + up * 0.35;
                                offer(open, bestG, closed, cur, nx, ny, nz, MoveType.FLY_HOP, cur.g + cost, goal);
                                break;
                            }
                        }
                    }

                    // Descend 1..maxSafeFall (only if stepping into air at cur.y)
                    if (isPassableBody(lvl, nx, cur.y, nz, cap, m)) {
                        for (int drop = 1; drop <= cap.maxSafeFall(); drop++) {
                            int ny = cur.y - drop;
                            if (ny <= voidY + 1) break;
                            if (!isPassable(lvl, nx, ny, nz, m)) break;
                            if (hasSupport(lvl, nx, ny - 1, nz, m) && canStandAt(lvl, nx, ny, nz, cap, voidY, m)) {
                                double cost = 1.05 + drop * 0.25 + tacticalPenalty(lvl, nx, ny, nz, occupiedByAllies, m);
                                offer(open, bestG, closed, cur, nx, ny, nz, MoveType.DESCEND, cur.g + cost, goal);
                                break;
                            }
                        }
                    }

                    // Baritone Parkour sprint-jump across 1, 2, or 3 block gaps (landing at cur.y, cur.y+1, or cur.y-1)
                    if (cap.canParkour() && isPassableBody(lvl, nx, cur.y, nz, cap, m) && !hasSupport(lvl, nx, cur.y - 1, nz, m)) {
                        for (int span = 2; span <= 4; span++) {
                            int lx = cur.x + d[0] * span;
                            int lz = cur.z + d[1] * span;
                            // Verify air corridor along the jump arc
                            boolean arcClear = true;
                            for (int s = 1; s < span; s++) {
                                int mx = cur.x + d[0] * s;
                                int mz = cur.z + d[1] * s;
                                if (!isPassableBody(lvl, mx, cur.y, mz, cap, m) || !isPassable(lvl, mx, cur.y + 2, mz, m)) {
                                    arcClear = false;
                                    break;
                                }
                            }
                            if (!arcClear) break;
                            for (int dy : new int[]{0, -1, 1}) {
                                if (span == 4 && dy > 0) continue; // Can't 3-gap + 1-up without boost
                                int ly = cur.y + dy;
                                if (canStandAt(lvl, lx, ly, lz, cap, voidY, m)) {
                                    double cost = 1.6 + span * 0.55 + (dy > 0 ? 0.5 : 0.0);
                                    offer(open, bestG, closed, cur, lx, ly, lz, MoveType.PARKOUR, cur.g + cost, goal);
                                    break;
                                }
                            }
                        }
                    }
                }
            }

            // 2. Corner-safe Diagonal walking
            for (int[] d : DIAGONAL) {
                int nx = cur.x + d[0];
                int nz = cur.z + d[1];
                if (canStandAt(lvl, nx, cur.y, nz, cap, voidY, m)
                        && isPassableBody(lvl, cur.x + d[0], cur.y, cur.z, cap, m)
                        && isPassableBody(lvl, cur.x, cur.y, cur.z + d[1], cap, m)) {
                    double cost = 1.414 + tacticalPenalty(lvl, nx, cur.y, nz, occupiedByAllies, m);
                    offer(open, bestG, closed, cur, nx, cur.y, nz, MoveType.WALK, cur.g + cost, goal);
                }
            }

            // 3. Vertical climbing (ladders/vines OR wall-climbing Origins)
            BlockState curState = lvl.getBlockState(m.set(cur.x, cur.y, cur.z));
            boolean onLadder = isClimbable(curState);
            boolean canClimbHere = onLadder || (cap.canWallClimb() && hasAdjacentSolidWall(lvl, cur.x, cur.y, cur.z, m));
            if (canClimbHere) {
                int upY = cur.y + 1;
                if (isPassableBody(lvl, cur.x, upY, cur.z, cap, m)) {
                    boolean stillClimb = isClimbable(lvl.getBlockState(m.set(cur.x, upY, cur.z)))
                            || (cap.canWallClimb() && hasAdjacentSolidWall(lvl, cur.x, upY, cur.z, m));
                    if (stillClimb || canStandAt(lvl, cur.x, upY, cur.z, cap, voidY, m)) {
                        offer(open, bestG, closed, cur, cur.x, upY, cur.z, MoveType.CLIMB, cur.g + 1.35, goal);
                    }
                    // Step off onto top of wall/ladder
                    for (int[] d : CARDINAL) {
                        int tx = cur.x + d[0];
                        int tz = cur.z + d[1];
                        if (canStandAt(lvl, tx, upY, tz, cap, voidY, m)) {
                            offer(open, bestG, closed, cur, tx, upY, tz, MoveType.ASCEND, cur.g + 1.5, goal);
                        }
                    }
                }
            }
        }

        return reconstruct(bestSoFar);
    }

    /**
     * Finds a nearby standable cover tile that blocks direct line-of-sight from threatEye.
     */
    public static BlockPos findCoverPos(ServerLevel lvl, Mob bot, Vec3 threatEye, Capabilities cap, double voidY) {
        BlockPos origin = bot.blockPosition();
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        for (int dx = -8; dx <= 8; dx += 2) {
            for (int dz = -8; dz <= 8; dz += 2) {
                if (dx == 0 && dz == 0) continue;
                for (int dy = -2; dy <= 2; dy++) {
                    int x = origin.getX() + dx;
                    int y = origin.getY() + dy;
                    int z = origin.getZ() + dz;
                    if (!canStandAt(lvl, x, y, z, cap, voidY, m)) continue;
                    Vec3 candidateEye = new Vec3(x + 0.5, y + bot.getEyeHeight(), z + 0.5);
                    HitResult hit = lvl.clip(new ClipContext(threatEye, candidateEye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bot));
                    if (hit.getType() != HitResult.Type.MISS) {
                        double distToBot = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        double distToThreat = candidateEye.distanceTo(threatEye);
                        // Prefer close cover that isn't right next to the enemy
                        double score = distToBot - Math.min(distToThreat, 16.0) * 0.25;
                        if (score < bestScore) {
                            bestScore = score;
                            best = new BlockPos(x, y, z);
                        }
                    }
                }
            }
        }
        return best;
    }

    /**
     * Computes a flanking waypoint offset laterally to the left or right of the target.
     */
    public static BlockPos findFlankGoal(ServerLevel lvl, BlockPos botPos, BlockPos targetPos,
                                         boolean leftSide, Capabilities cap, double voidY) {
        double dx = targetPos.getX() - botPos.getX();
        double dz = targetPos.getZ() - botPos.getZ();
        double len = Math.hypot(dx, dz);
        if (len < 6.0) return targetPos;
        double nx = dx / len;
        double nz = dz / len;
        // Perpendicular unit vector
        double px = leftSide ? -nz : nz;
        double pz = leftSide ? nx : -nx;

        double midX = botPos.getX() + dx * 0.62 + px * Math.min(10.0, len * 0.42);
        double midZ = botPos.getZ() + dz * 0.62 + pz * Math.min(10.0, len * 0.42);
        BlockPos raw = new BlockPos((int) Math.floor(midX), targetPos.getY(), (int) Math.floor(midZ));
        BlockPos snapped = snapToStandable(lvl, raw, cap);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        if (canStandAt(lvl, snapped.getX(), snapped.getY(), snapped.getZ(), cap, voidY, m)) {
            return snapped;
        }
        return targetPos;
    }

    /**
     * Tick-by-tick Baritone movement physics executor for a Mob following a computed path.
     * Returns true if the bot made progress or is actively traversing; false if path ended.
     */
    public static boolean stepAlongPath(Mob bot, List<Waypoint> path, int[] indexRef, Capabilities cap) {
        if (path == null || path.isEmpty() || indexRef[0] >= path.size()) {
            return false;
        }

        // Advance past waypoints already reached
        while (indexRef[0] < path.size()) {
            Waypoint wp = path.get(indexRef[0]);
            Vec3 c = wp.center();
            double hDist = Math.hypot(c.x - bot.getX(), c.z - bot.getZ());
            double vDist = Math.abs(c.y - bot.getY());
            double thresh = (wp.move() == MoveType.PARKOUR || wp.move() == MoveType.FLY_HOP) ? 0.65 : 0.78;
            if (hDist < thresh && vDist < 1.15) {
                indexRef[0]++;
            } else {
                break;
            }
        }
        if (indexRef[0] >= path.size()) {
            return false;
        }

        Waypoint cur = path.get(indexRef[0]);
        Vec3 target = cur.center();
        double dx = target.x - bot.getX();
        double dz = target.z - bot.getZ();
        double dy = target.y - bot.getY();
        double hDist = Math.hypot(dx, dz);

        if (hDist > 0.001) {
            double dirX = dx / hDist;
            double dirZ = dz / hDist;
            double baseSpeed = 0.255 * cap.speedMultiplier();

            Vec3 vel = bot.getDeltaMovement();
            double newY = vel.y;

            switch (cur.move()) {
                case PARKOUR -> {
                    // Sprint-jump across gaps with Baritone-style forward boost
                    double parkourSpeed = Math.max(baseSpeed * 1.28, 0.34);
                    if (bot.onGround()) {
                        newY = 0.44 + (dy > 0.3 ? 0.06 : 0.0);
                    }
                    bot.setDeltaMovement(dirX * parkourSpeed, newY, dirZ * parkourSpeed);
                }
                case FLY_HOP -> {
                    // Aerial boost over obstacles/barricades
                    double flySpeed = Math.max(baseSpeed * 1.2, 0.32);
                    if (dy > 0.2 || bot.onGround()) {
                        newY = Math.max(newY, 0.48);
                    }
                    bot.setDeltaMovement(dirX * flySpeed, newY, dirZ * flySpeed);
                }
                case CLIMB -> {
                    // Wall / ladder climbing upward
                    newY = dy >= -0.1 ? 0.26 : -0.18;
                    bot.setDeltaMovement(dirX * baseSpeed * 0.7, newY, dirZ * baseSpeed * 0.7);
                    bot.resetFallDistance();
                }
                case ASCEND -> {
                    double ascSpeed = baseSpeed * 1.05;
                    if (bot.onGround() && (dy > 0.45 || bot.horizontalCollision)) {
                        newY = 0.43 + (cap.maxJumpHeight() >= 2 && dy > 1.2 ? 0.16 : 0.0);
                    }
                    bot.setDeltaMovement(dirX * ascSpeed, newY, dirZ * ascSpeed);
                }
                case DESCEND, WALK -> {
                    double moveSpeed = baseSpeed * (bot.onGround() ? 1.08 : 0.92);
                    if (bot.onGround() && bot.horizontalCollision && dy > -0.2) {
                        newY = 0.43;
                    }
                    // Smooth horizontal blend for crisp movement without jitter
                    double blend = bot.onGround() ? 0.65 : 0.35;
                    double vx = vel.x * (1.0 - blend) + dirX * moveSpeed * blend;
                    double vz = vel.z * (1.0 - blend) + dirZ * moveSpeed * blend;
                    bot.setDeltaMovement(vx, newY, vz);
                }
            }
            bot.hasImpulse = true;
            bot.setSprinting(true);
        } else if (cur.move() == MoveType.CLIMB) {
            bot.setDeltaMovement(0, 0.26, 0);
            bot.resetFallDistance();
        }
        return true;
    }

    private static void offer(PriorityQueue<Node> open, Map<Long, Double> bestG, Set<Long> closed,
                              Node parent, int x, int y, int z, MoveType move, double g, BlockPos goal) {
        long key = BlockPos.asLong(x, y, z);
        if (closed.contains(key)) return;
        Double prev = bestG.get(key);
        if (prev != null && g >= prev) return;
        bestG.put(key, g);
        open.add(new Node(x, y, z, move, parent, g, heuristic(x, y, z, goal)));
    }

    private static double heuristic(int x, int y, int z, BlockPos goal) {
        int dx = Math.abs(x - goal.getX());
        int dz = Math.abs(z - goal.getZ());
        int dy = Math.abs(y - goal.getY());
        int min = Math.min(dx, dz);
        int max = Math.max(dx, dz);
        return (max - min) + min * 1.4142 + dy * 1.2;
    }

    private static double tacticalPenalty(ServerLevel lvl, int x, int y, int z, Set<Long> occupiedByAllies, BlockPos.MutableBlockPos m) {
        double pen = 0.0;
        if (occupiedByAllies != null && occupiedByAllies.contains(BlockPos.asLong(x, y, z))) {
            pen += 2.2;
        }
        // Slight preference for cover-adjacent blocks (wall next to body)
        boolean nearCover = hasAdjacentSolidWall(lvl, x, y, z, m);
        if (!nearCover) {
            pen += 0.12;
        }
        return pen;
    }

    private static List<Waypoint> reconstruct(Node end) {
        LinkedList<Waypoint> list = new LinkedList<>();
        Node cur = end;
        while (cur != null && cur.parent != null) {
            list.addFirst(new Waypoint(new BlockPos(cur.x, cur.y, cur.z), cur.move));
            cur = cur.parent;
        }
        return new ArrayList<>(list);
    }

    private static BlockPos snapToStandable(ServerLevel lvl, BlockPos p, Capabilities cap) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        if (canStandAt(lvl, p.getX(), p.getY(), p.getZ(), cap, -1000, m)) return p;
        for (int dy = 1; dy <= 3; dy++) {
            if (canStandAt(lvl, p.getX(), p.getY() + dy, p.getZ(), cap, -1000, m)) return p.above(dy);
            if (canStandAt(lvl, p.getX(), p.getY() - dy, p.getZ(), cap, -1000, m)) return p.below(dy);
        }
        return p;
    }

    private static boolean canStandAt(ServerLevel lvl, int x, int y, int z, Capabilities cap, double voidY, BlockPos.MutableBlockPos m) {
        if (y <= voidY + 1) return false;
        if (!hasSupport(lvl, x, y - 1, z, m)) return false;
        return isPassableBody(lvl, x, y, z, cap, m);
    }

    private static boolean isPassableBody(ServerLevel lvl, int x, int y, int z, Capabilities cap, BlockPos.MutableBlockPos m) {
        if (!isPassable(lvl, x, y, z, m)) return false;
        if (cap.smallBody()) return true; // Tiny/Inchling bots fit through 1-block-tall spaces!
        return isPassable(lvl, x, y + 1, z, m);
    }

    private static boolean hasHeadroom(ServerLevel lvl, int x, int startY, int z, int blocks, BlockPos.MutableBlockPos m) {
        for (int i = 0; i < blocks; i++) {
            if (!isPassable(lvl, x, startY + i, z, m)) return false;
        }
        return true;
    }

    private static boolean hasSupport(ServerLevel lvl, int x, int y, int z, BlockPos.MutableBlockPos m) {
        BlockState st = lvl.getBlockState(m.set(x, y, z));
        if (st.isAir() || st.is(Blocks.LAVA) || st.is(Blocks.FIRE) || st.is(Blocks.MAGMA_BLOCK)) return false;
        return !st.getCollisionShape(lvl, m).isEmpty();
    }

    private static boolean isPassable(ServerLevel lvl, int x, int y, int z, BlockPos.MutableBlockPos m) {
        BlockState st = lvl.getBlockState(m.set(x, y, z));
        if (st.is(Blocks.LAVA) || st.is(Blocks.FIRE) || st.is(Blocks.SWEET_BERRY_BUSH) || st.is(Blocks.CACTUS)) return false;
        if (st.isAir() || isClimbable(st)) return true;
        return st.getCollisionShape(lvl, m).isEmpty();
    }

    private static boolean isClimbable(BlockState st) {
        return st.getBlock() instanceof LadderBlock || st.is(BlockTags.CLIMBABLE);
    }

    private static boolean hasAdjacentSolidWall(ServerLevel lvl, int x, int y, int z, BlockPos.MutableBlockPos m) {
        for (int[] d : CARDINAL) {
            BlockState st = lvl.getBlockState(m.set(x + d[0], y, z + d[1]));
            if (!st.getCollisionShape(lvl, m).isEmpty()) return true;
        }
        return false;
    }
}
