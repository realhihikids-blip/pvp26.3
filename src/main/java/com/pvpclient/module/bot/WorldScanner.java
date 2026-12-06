package com.pvpclient.module.bot;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.*;
import java.util.function.Predicate;

/**
 * Сканер мира: данжи (spawner / chest / mossy_cobblestone, шахты по рельсам) и видимые открытые руды.
 * Данжи ищутся только в загруженных клиентом чанках (зависит от view distance).
 * Чанки сканируются порциями (по 3 за тик) и кэшируются.
 */
public final class WorldScanner {
    public record Target(BlockPos pos, String kind, boolean chest) {}
    private record ChunkInfo(long at, List<BlockPos> spawners, List<BlockPos> chests, List<BlockPos> mossy, List<BlockPos> rails) {}

    private static final Set<Block> ORES = Set.of(
            Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE,
            Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE,
            Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE,
            Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE);

    private final Minecraft mc = Minecraft.getInstance();
    private final Map<Long, ChunkInfo> chunks = new HashMap<>();
    private final ArrayDeque<Long> queue = new ArrayDeque<>();
    private final Set<Long> done = new HashSet<>();
    private final Map<Long, Integer> fails = new HashMap<>();
    private final Set<Long> badOres = new HashSet<>();
    private List<Target> targets = List.of();
    private BlockPos ore;
    private long tick;

    public List<Target> targets() { return targets; }
    public Target nearest() { return targets.isEmpty() ? null : targets.get(0); }
    public BlockPos ore() { return ore; }
    public void clearOre() { ore = null; }
    public void markDone(BlockPos p) { done.add(p.asLong()); }
    public void fail(BlockPos p) { if (fails.merge(p.asLong(), 1, Integer::sum) >= 3) done.add(p.asLong()); }
    public void badOre(BlockPos p) { badOres.add(p.asLong()); if (p.equals(ore)) ore = null; }

    public void reset() { chunks.clear(); queue.clear(); done.clear(); fails.clear(); badOres.clear(); targets = List.of(); ore = null; }

    private static long key(int cx, int cz) { return ((long) cx << 32) | (cz & 0xFFFFFFFFL); }

    public void tick(int radius, int oreRadius) {
        if (mc.level == null || mc.player == null) return;
        tick++;
        if (tick % 40 == 1) refill(radius);
        for (int i = 0; i < 3 && !queue.isEmpty(); i++) scan(queue.poll());
        if (tick % 20 == 0) rebuild(radius);
        // Цель руды «липкая»: не переключаемся на более близкую руду, пока не добыли текущую —
        // иначе в жилах руды (несколько блоков рядом) бот дёргается между ними и никогда не долбивает до конца.
        if (ore != null && !ORES.contains(mc.level.getBlockState(ore).getBlock())) ore = null;
        if (tick % 10 == 0 && ore == null) ore = findOre(oreRadius);
    }

    // ---------------- чанки ----------------
    private void refill(int radius) {
        queue.clear();
        int pcx = mc.player.getBlockX() >> 4, pcz = mc.player.getBlockZ() >> 4;
        int r = radius / 16 + 1;
        List<long[]> stale = new ArrayList<>();
        for (int cx = pcx - r; cx <= pcx + r; cx++) {
            for (int cz = pcz - r; cz <= pcz + r; cz++) {
                ChunkInfo ci = chunks.get(key(cx, cz));
                if (ci == null || tick - ci.at() > 600) {
                    stale.add(new long[]{key(cx, cz), (long) (cx - pcx) * (cx - pcx) + (long) (cz - pcz) * (cz - pcz)});
                }
            }
        }
        stale.sort(Comparator.comparingLong(a -> a[1]));
        for (long[] s : stale) queue.add(s[0]);
    }

    private void scan(long k) {
        int cx = (int) (k >> 32), cz = (int) k;
        LevelChunk ch = mc.level.getChunkSource().getChunkNow(cx, cz);
        if (ch == null) return;
        List<BlockPos> sp = new ArrayList<>(), chests = new ArrayList<>(), mossy = new ArrayList<>(), rails = new ArrayList<>();
        for (BlockEntity be : ch.getBlockEntities().values()) {
            if (be instanceof SpawnerBlockEntity) sp.add(be.getBlockPos());
            else if (be instanceof ChestBlockEntity) chests.add(be.getBlockPos());
        }
        LevelChunkSection[] sections = ch.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection sec = sections[i];
            if (sec == null || sec.hasOnlyAir()) continue;
            boolean hasMossy = sec.maybeHas(s -> s.is(Blocks.MOSSY_COBBLESTONE));
            boolean hasRail = sec.maybeHas(s -> s.is(Blocks.RAIL));
            if (!hasMossy && !hasRail) continue;
            int baseY = ch.getSectionYFromSectionIndex(i) << 4;
            for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                BlockState s = sec.getBlockState(x, y, z);
                if (hasMossy && s.is(Blocks.MOSSY_COBBLESTONE) && mossy.size() < 600) mossy.add(new BlockPos(cx * 16 + x, baseY + y, cz * 16 + z));
                else if (hasRail && s.is(Blocks.RAIL) && rails.size() < 300) rails.add(new BlockPos(cx * 16 + x, baseY + y, cz * 16 + z));
            }
        }
        chunks.put(k, new ChunkInfo(tick, sp, chests, mossy, rails));
    }

    private void rebuild(int radius) {
        Vec3 me = mc.player.position();
        List<BlockPos> sp = new ArrayList<>(), ch = new ArrayList<>(), ms = new ArrayList<>(), rl = new ArrayList<>();
        for (ChunkInfo ci : chunks.values()) { sp.addAll(ci.spawners()); ch.addAll(ci.chests()); ms.addAll(ci.mossy()); rl.addAll(ci.rails()); }

        List<Target> out = new ArrayList<>();
        for (BlockPos c : ch) {
            if (done.contains(c.asLong()) || Vec3.atCenterOf(c).distanceTo(me) > radius) continue;
            boolean spawner = near(c, sp, 10) > 0;
            int moss = near(c, ms, 8), rail = near(c, rl, 8);
            if (spawner) out.add(new Target(c, "spawner-dungeon", true));
            else if (moss >= 3) out.add(new Target(c, "mossy-dungeon", true));
            else if (rail >= 3) out.add(new Target(c, "mineshaft", true));
        }
        for (BlockPos s : sp) { // спавнер без сундука рядом — просто ориентир для подхода
            if (done.contains(s.asLong()) || Vec3.atCenterOf(s).distanceTo(me) > radius) continue;
            if (near(s, ch, 10) == 0) out.add(new Target(s, "spawner", false));
        }
        out.sort(Comparator.comparingDouble(t -> Vec3.atCenterOf(t.pos()).distanceTo(me)));
        targets = out;
    }

    private static int near(BlockPos p, List<BlockPos> list, double r) {
        int n = 0;
        double r2 = r * r;
        for (BlockPos q : list) if (p.distSqr(q) <= r2) n++;
        return n;
    }

    // ---------------- руды и видимость ----------------
    public boolean visible(BlockPos p) {
        Vec3 eye = mc.player.getEyePosition();
        BlockHitResult r = mc.level.clip(new ClipContext(eye, Vec3.atCenterOf(p),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return r.getType() == HitResult.Type.BLOCK && r.getBlockPos().equals(p);
    }

    private boolean lavaNear(BlockPos p) {
        for (Direction d : Direction.values()) {
            if (mc.level.getFluidState(p.relative(d)).is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    /** Ближайшая ВИДИМАЯ (есть прямая видимость) руда в радиусе, без лавы рядом. */
    private BlockPos findOre(int r) {
        BlockPos c = mc.player.blockPosition();
        List<BlockPos> cand = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++) {
            m.set(c.getX() + x, c.getY() + y, c.getZ() + z);
            if (!ORES.contains(mc.level.getBlockState(m).getBlock())) continue;
            if (badOres.contains(m.asLong())) continue;
            cand.add(m.immutable());
        }
        cand.sort(Comparator.comparingDouble(p -> p.distSqr(c)));
        int checked = 0;
        for (BlockPos p : cand) {
            if (checked++ > 12) break;
            if (!lavaNear(p) && visible(p)) return p;
        }
        return null;
    }

    /** Ближайший блок по условию (для сбора материалов на крафт); блок должен касаться свободной клетки. */
    public BlockPos findNearest(Predicate<BlockState> pred, int r) {
        BlockPos c = mc.player.blockPosition();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++) {
            m.set(c.getX() + x, c.getY() + y, c.getZ() + z);
            double d = m.distSqr(c);
            if (d >= bd || !pred.test(mc.level.getBlockState(m))) continue;
            if (badOres.contains(m.asLong()) || lavaNear(m)) continue;
            boolean open = false;
            for (Direction dir : Direction.values()) if (BotUtil.passable(mc.level, m.relative(dir))) { open = true; break; }
            if (open) { bd = d; best = m.immutable(); }
        }
        return best;
    }
}
