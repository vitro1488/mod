package com.smartvillages;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.LinkedHashMap;
import java.util.Map;

/** Чертежи построек. Порядок вставки = порядок строительства (снизу вверх). */
public final class Blueprints {
    public static final int R = 28; // радиус забора

    public record Plan(BlockPos[] pos, BlockState[] st) {}

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private static Plan toPlan(Map<BlockPos, BlockState> m) {
        BlockPos[] p = m.keySet().toArray(new BlockPos[0]);
        BlockState[] s = new BlockState[p.length];
        for (int i = 0; i < p.length; i++) s[i] = m.get(p[i]);
        return new Plan(p, s);
    }

    // ---------- забор ----------
    public static BlockPos ring(BlockPos c, int r, int i) {
        int side = i / (2 * r), off = i % (2 * r);
        return switch (side) {
            case 0 -> new BlockPos(c.getX() - r + off, 0, c.getZ() - r);
            case 1 -> new BlockPos(c.getX() + r, 0, c.getZ() - r + off);
            case 2 -> new BlockPos(c.getX() + r - off, 0, c.getZ() + r);
            default -> new BlockPos(c.getX() - r, 0, c.getZ() + r - off);
        };
    }

    // ---------- участки и дома ----------
    /** Левые верхние углы участков 11x11 относительно центра деревни (обходят бункер, сундук и вход в шахту). */
    public static final int[][] SLOTS = {{-25, -25}, {-14, -25}, {-3, -25}, {8, -25}, {-25, -14}, {-14, -14}, {-3, -14}, {8, -14},
            {-25, -3}, {-14, -3}, {8, -3}};
    public static final int HOUSE_VARIANTS = 10;

    private static Block[] wallB() { return new Block[]{Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.BIRCH_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.ACACIA_PLANKS,
            Blocks.JUNGLE_PLANKS, Blocks.MANGROVE_PLANKS, Blocks.CHERRY_PLANKS, Blocks.STONE_BRICKS, Blocks.SMOOTH_SANDSTONE}; }
    private static Block[] logB() { return new Block[]{Blocks.OAK_LOG, Blocks.SPRUCE_LOG, Blocks.BIRCH_LOG, Blocks.DARK_OAK_LOG, Blocks.ACACIA_LOG,
            Blocks.JUNGLE_LOG, Blocks.MANGROVE_LOG, Blocks.CHERRY_LOG, Blocks.STRIPPED_OAK_LOG, Blocks.CUT_SANDSTONE}; }
    private static Block[] baseB() { return new Block[]{Blocks.COBBLESTONE, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.COBBLED_DEEPSLATE, Blocks.SANDSTONE,
            Blocks.MOSSY_COBBLESTONE, Blocks.MUD_BRICKS, Blocks.STONE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.SANDSTONE}; }
    private static Block[] roofB() { return new Block[]{Blocks.DARK_OAK_STAIRS, Blocks.STONE_BRICK_STAIRS, Blocks.SPRUCE_STAIRS, Blocks.DEEPSLATE_TILE_STAIRS, Blocks.ACACIA_STAIRS,
            Blocks.MOSSY_COBBLESTONE_STAIRS, Blocks.MUD_BRICK_STAIRS, Blocks.CHERRY_STAIRS, Blocks.DEEPSLATE_BRICK_STAIRS, Blocks.SANDSTONE_STAIRS}; }
    private static Block[] ridgeB() { return new Block[]{Blocks.DARK_OAK_PLANKS, Blocks.STONE_BRICKS, Blocks.SPRUCE_PLANKS, Blocks.DEEPSLATE_TILES, Blocks.ACACIA_PLANKS,
            Blocks.MOSSY_COBBLESTONE, Blocks.MUD_BRICKS, Blocks.CHERRY_PLANKS, Blocks.DEEPSLATE_BRICKS, Blocks.SANDSTONE}; }
    private static Block[] doorB() { return new Block[]{Blocks.OAK_DOOR, Blocks.SPRUCE_DOOR, Blocks.BIRCH_DOOR, Blocks.DARK_OAK_DOOR, Blocks.ACACIA_DOOR,
            Blocks.JUNGLE_DOOR, Blocks.MANGROVE_DOOR, Blocks.CHERRY_DOOR, Blocks.OAK_DOOR, Blocks.BIRCH_DOOR}; }
    private static final int[] H_W = {7, 9, 9, 9, 7, 9, 7, 9, 9, 7};
    private static final int[] H_D = {7, 7, 9, 7, 7, 7, 9, 7, 9, 7};

    /** 10 разных домов: размеры, материалы, крыша двускатная, крыльцо с фонарём, окна, кровати и мебель. */
    public static Plan house(BlockPos o, int variant) {
        int vi = Math.floorMod(variant, HOUSE_VARIANTS);
        BlockState wall = wallB()[vi].defaultBlockState(), log = logB()[vi].defaultBlockState(), base = baseB()[vi].defaultBlockState();
        Block roofBlock = roofB()[vi];
        BlockState ridge = ridgeB()[vi].defaultBlockState(), pane = Blocks.GLASS_PANE.defaultBlockState();
        int w = H_W[vi], d = H_D[vi], h = 4, mid = (d - 1) / 2, dx = w / 2;
        Map<BlockPos, BlockState> m = new LinkedHashMap<>();

        for (int y = -3; y <= -1; y++) for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) m.put(o.offset(x, y, z), y == -1 ? wall : base);
        for (int y = 0; y <= h + mid + 2; y++) for (int x = -1; x <= w; x++) for (int z = -1; z <= d; z++) m.put(o.offset(x, y, z), AIR);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) for (int z = 0; z < d; z++) {
            if (x != 0 && x != w - 1 && z != 0 && z != d - 1) continue;
            boolean corner = (x == 0 || x == w - 1) && (z == 0 || z == d - 1);
            m.put(o.offset(x, y, z), corner ? log : (y == 0 ? base : wall));
        }
        int[][] win = {{1, 0}, {w - 2, 0}, {2, d - 1}, {w - 3, d - 1}, {0, d / 2}, {w - 1, d / 2}};
        for (int[] q : win) { m.put(o.offset(q[0], 1, q[1]), pane); m.put(o.offset(q[0], 2, q[1]), pane); }
        for (int x = 1; x < w - 1; x++) for (int z = 1; z < d - 1; z++) m.put(o.offset(x, h - 1, z), wall);

        // двускатная крыша
        for (int k = 0; k <= mid; k++) {
            int y = h + k, zn = -1 + k, zs = d - k;
            BlockState sN = roofBlock.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH);
            BlockState sS = roofBlock.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
            for (int x = -1; x <= w; x++) { m.put(o.offset(x, y, zn), sN); m.put(o.offset(x, y, zs), sS); }
            for (int z = k; z <= d - 1 - k; z++) { m.put(o.offset(0, y, z), wall); m.put(o.offset(w - 1, y, z), wall); }
        }
        for (int x = -1; x <= w; x++) m.put(o.offset(x, h + mid + 1, mid), ridge);

        // дверь, крыльцо, фонарь, цветы
        BlockState dl = doorB()[vi].defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        m.put(o.offset(dx, 0, 0), dl);
        m.put(o.offset(dx, 1, 0), dl.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        for (int y = 0; y <= 2; y++) { m.put(o.offset(dx - 1, y, -1), log); m.put(o.offset(dx + 1, y, -1), log); }
        BlockState awning = roofBlock.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH);
        for (int x = dx - 1; x <= dx + 1; x++) m.put(o.offset(x, 3, -1), awning);
        m.put(o.offset(dx, 2, -1), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        m.put(o.offset(0, 0, -1), Blocks.POPPY.defaultBlockState());
        m.put(o.offset(w - 1, 0, -1), Blocks.DANDELION.defaultBlockState());

        // интерьер: 2 кровати, верстак, печь, бочка, сундук, книжная полка, ковёр, фонарь
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        for (int x : new int[]{1, w - 2}) {
            m.put(o.offset(x, 0, d - 3), bed.setValue(BedBlock.PART, BedPart.FOOT));
            m.put(o.offset(x, 0, d - 2), bed.setValue(BedBlock.PART, BedPart.HEAD));
        }
        m.put(o.offset(1, 0, 1), Blocks.CRAFTING_TABLE.defaultBlockState());
        m.put(o.offset(1, 1, 1), Blocks.LANTERN.defaultBlockState());
        m.put(o.offset(2, 0, 1), Blocks.FURNACE.defaultBlockState());
        m.put(o.offset(w - 3, 0, 1), Blocks.BARREL.defaultBlockState());
        m.put(o.offset(w - 2, 0, 1), Blocks.CHEST.defaultBlockState());
        m.put(o.offset(w - 2, 0, d / 2), Blocks.BOOKSHELF.defaultBlockState());
        m.put(o.offset(w - 2, 1, d / 2), Blocks.BOOKSHELF.defaultBlockState());
        for (int z = 2; z <= d - 4; z++) m.put(o.offset(dx, 0, z), Blocks.RED_CARPET.defaultBlockState());
        return toPlan(m);
    }

    /** Грядки 9x9: вода посередине, пшеница, морковь, картофель, забор с калиткой и факелами. */
    public static Plan farm(BlockPos o) {
        Map<BlockPos, BlockState> m = new LinkedHashMap<>();
        for (int y = 0; y <= 2; y++) for (int x = 0; x <= 8; x++) for (int z = 0; z <= 8; z++) m.put(o.offset(x, y, z), AIR);
        BlockState farmland = Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7);
        for (int x = 0; x <= 8; x++) for (int z = 0; z <= 8; z++) {
            boolean edge = x == 0 || x == 8 || z == 0 || z == 8;
            if (edge) {
                m.put(o.offset(x, -1, z), Blocks.DIRT.defaultBlockState());
                boolean gate = x == 4 && z == 0;
                m.put(o.offset(x, 0, z), gate ? Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.NORTH)
                        : Blocks.OAK_FENCE.defaultBlockState());
            } else if (x == 4) {
                m.put(o.offset(x, -1, z), Blocks.WATER.defaultBlockState());
            } else {
                m.put(o.offset(x, -1, z), farmland);
                m.put(o.offset(x, 0, z), x < 4 ? Blocks.WHEAT.defaultBlockState() : (z % 2 == 1 ? Blocks.CARROTS.defaultBlockState() : Blocks.POTATOES.defaultBlockState()));
            }
        }
        for (int[] c : new int[][]{{0, 0}, {8, 0}, {0, 8}, {8, 8}}) m.put(o.offset(c[0], 1, c[1]), Blocks.TORCH.defaultBlockState());
        return toPlan(m);
    }

    /** Каменные ворота: столбы и арка из каменного кирпича, створки — железные двери (открывают только жители). */
    public static Plan gate(boolean alongX) {
        Map<BlockPos, BlockState> m = new LinkedHashMap<>();
        BlockState sb = Blocks.STONE_BRICKS.defaultBlockState(), slab = Blocks.STONE_BRICK_SLAB.defaultBlockState();
        Direction face = alongX ? Direction.NORTH : Direction.EAST;
        BlockState dl = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, face).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState du = dl.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        for (int u = -2; u <= 2; u++) {
            for (int y = 0; y <= 4; y++) {
                BlockPos p = alongX ? new BlockPos(u, y, 0) : new BlockPos(0, y, u);
                if (Math.abs(u) == 2) m.put(p, y <= 3 ? sb : slab);
                else if (y == 2) m.put(p, AIR);
                else if (y == 3) m.put(p, sb);
                else if (y == 4) m.put(p, slab);
            }
        }
        for (int u = -1; u <= 1; u++) {
            m.put(alongX ? new BlockPos(u, 0, 0) : new BlockPos(0, 0, u), dl);
            m.put(alongX ? new BlockPos(u, 1, 0) : new BlockPos(0, 1, u), du);
        }
        return toPlan(m);
    }

    // ---------- бункер (серый бетон, проход 5x5, глубина до 15 блоков) ----------
    public static BlockPos bunkerOrigin(BlockPos c, int sy) { return new BlockPos(c.getX() - 20, sy, c.getZ() + 14); }
    /** Глубина: 15 блоков, но не глубже, чем позволяет мир (плоский мир — мельче). */
    public static int depthFor(int sy, int minY) { return Math.max(3, Math.min(15, sy - minY - 1)); }
    public static int len(int d) { return Math.max(d, 4); }
    private static int walk(int i, int d) { return Math.min(i, d); }

    public static BlockPos outerDoor(BlockPos o, int d) { return o.offset(1, -walk(1, d), 0); }
    public static BlockPos innerDoor(BlockPos o, int d) { int l = len(d); return o.offset(l - 1, -walk(l - 1, d), 0); }
    public static BlockPos inside(BlockPos o, int d) { return o.offset(len(d) + 8, -d, 0); }
    public static BlockPos front(BlockPos o) { return o.offset(-3, 0, 0); }
    public static BlockPos bunkerChest(BlockPos o, int d) { return o.offset(len(d) + 15, -d, 0); }

    public static boolean inBunker(BlockPos o, int d, BlockPos p) {
        return p.getX() >= o.getX() && p.getX() <= o.getX() + len(d) + 16
                && Math.abs(p.getZ() - o.getZ()) <= 8
                && p.getY() <= o.getY() - 1 && p.getY() >= o.getY() - d - 2;
    }

    public static Plan bunker(BlockPos o, int d) {
        Map<BlockPos, BlockState> m = new LinkedHashMap<>();
        BlockState c = Blocks.GRAY_CONCRETE.defaultBlockState();
        int sy = o.getY(), l = len(d), f = sy - d, ox = o.getX(), oz = o.getZ();

        // комната 15x15x5 (стены и пол/потолок — серый бетон)
        for (int y = f - 1; y <= f + 5; y++) for (int x = l; x <= l + 16; x++) for (int z = -8; z <= 8; z++) m.put(new BlockPos(ox + x, y, oz + z), c);
        for (int y = f; y <= f + 4; y++) for (int x = l + 1; x <= l + 15; x++) for (int z = -7; z <= 7; z++) m.put(new BlockPos(ox + x, y, oz + z), AIR);

        // проход 5 в ширину и 5 в высоту
        for (int i = 0; i <= l; i++) {
            int w = sy - walk(i, d);
            for (int z = -3; z <= 3; z++) {
                m.put(new BlockPos(ox + i, w - 1, oz + z), c);
                m.put(new BlockPos(ox + i, w + 5, oz + z), c);
            }
            for (int z = -2; z <= 2; z++) for (int y = w; y <= w + 4; y++) m.put(new BlockPos(ox + i, y, oz + z), AIR);
            for (int dz = -3; dz <= 3; dz += 6) for (int y = w - 1; y <= w + 5; y++) m.put(new BlockPos(ox + i, y, oz + dz), c);
        }

        // две двери из 5 железных створок (открывают только жители, см. мод)
        BlockState dl = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState du = dl.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        for (int i : new int[]{1, l - 1}) {
            int w = sy - walk(i, d);
            for (int z = -2; z <= 2; z++) {
                m.put(new BlockPos(ox + i, w, oz + z), dl);
                m.put(new BlockPos(ox + i, w + 1, oz + z), du);
                for (int y = w + 2; y <= w + 4; y++) m.put(new BlockPos(ox + i, y, oz + z), c);
            }
        }
        // кнопки только с внутренней стороны
        BlockState btn = Blocks.STONE_BUTTON.defaultBlockState().setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, Direction.NORTH);
        m.put(new BlockPos(ox + 2, sy - walk(2, d) + 1, oz + 2), btn);
        m.put(new BlockPos(ox + l, f + 1, oz + 2), btn);

        // свет: потолок прохода и комнаты
        BlockState sea = Blocks.SEA_LANTERN.defaultBlockState();
        for (int i = 3; i < l; i += 4) m.put(new BlockPos(ox + i, sy - walk(i, d) + 4, oz), sea);
        for (int x : new int[]{l + 3, l + 8, l + 13}) for (int z : new int[]{-4, 0, 4}) m.put(new BlockPos(ox + x, f + 4, oz + z), sea);

        // 32 кровати: 4 ряда по 8, проход посередине (z -2..2)
        BlockState bedN = Blocks.GRAY_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        BlockState bedS = Blocks.GRAY_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        for (int x = l + 1; x <= l + 15; x += 2) {
            for (int zf : new int[]{-7, -4}) {
                m.put(new BlockPos(ox + x, f, oz + zf), bedN.setValue(BedBlock.PART, BedPart.FOOT));
                m.put(new BlockPos(ox + x, f, oz + zf + 1), bedN.setValue(BedBlock.PART, BedPart.HEAD));
            }
            for (int zf : new int[]{7, 4}) {
                m.put(new BlockPos(ox + x, f, oz + zf), bedS.setValue(BedBlock.PART, BedPart.FOOT));
                m.put(new BlockPos(ox + x, f, oz + zf - 1), bedS.setValue(BedBlock.PART, BedPart.HEAD));
            }
        }
        m.put(bunkerChest(o, d), Blocks.CHEST.defaultBlockState());
        return toPlan(m);
    }
}
