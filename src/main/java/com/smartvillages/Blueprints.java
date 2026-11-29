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

    // ---------- офис ----------
    public static BlockPos officeCorner(BlockPos c) { return new BlockPos(c.getX() + 4, 0, c.getZ() - 24); }

    public static Plan office(BlockPos o) {
        Map<BlockPos, BlockState> m = new LinkedHashMap<>();
        BlockState brick = Blocks.STONE_BRICKS.defaultBlockState();
        BlockState plank = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockState pane = Blocks.GLASS_PANE.defaultBlockState();
        BlockState roof = Blocks.DEEPSLATE_BRICKS.defaultBlockState();

        for (int y = -4; y <= -1; y++) for (int x = 0; x <= 20; x++) for (int z = 0; z <= 20; z++) m.put(o.offset(x, y, z), brick);
        for (int y = 0; y <= 14; y++) for (int x = 0; x <= 20; x++) for (int z = 0; z <= 20; z++) m.put(o.offset(x, y, z), AIR);
        for (int y = 0; y <= 13; y++) for (int x = 0; x <= 20; x++) for (int z = 0; z <= 20; z++) {
            if (x != 0 && x != 20 && z != 0 && z != 20) continue;
            boolean edgeWin = (y % 5 == 2 || y % 5 == 3) && ((x + z) % 2 == 0) && !((x == 0 || x == 20) && (z == 0 || z == 20));
            m.put(o.offset(x, y, z), edgeWin ? pane : brick);
        }
        for (int y : new int[]{4, 9}) for (int x = 1; x <= 19; x++) for (int z = 1; z <= 19; z++) m.put(o.offset(x, y, z), plank);
        for (int x = 1; x <= 4; x++) m.put(o.offset(x, 4, 1), AIR);
        for (int x = 16; x <= 19; x++) m.put(o.offset(x, 9, 19), AIR);

        BlockState stE = Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        BlockState stW = Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
        for (int i = 0; i <= 4; i++) {
            for (int k = 0; k < i; k++) m.put(o.offset(1 + i, k, 1), brick);
            m.put(o.offset(1 + i, i, 1), stE);
            for (int k = 5; k < 5 + i; k++) m.put(o.offset(19 - i, k, 19), brick);
            m.put(o.offset(19 - i, 5 + i, 19), stW);
        }
        for (int x = 0; x <= 20; x++) for (int z = 0; z <= 20; z++) m.put(o.offset(x, 14, z), roof);

        BlockState bedS = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        for (int fl = 0; fl < 3; fl++) {
            int fy = fl * 5;
            for (int x = 3; x <= 17; x += 2) for (int zr : new int[]{12, 16}) {
                m.put(o.offset(x, fy, zr), bedS.setValue(BedBlock.PART, BedPart.FOOT));
                m.put(o.offset(x, fy, zr + 1), bedS.setValue(BedBlock.PART, BedPart.HEAD));
            }
            m.put(o.offset(12, fy, 3), Blocks.CRAFTING_TABLE.defaultBlockState());
            m.put(o.offset(13, fy, 3), Blocks.FURNACE.defaultBlockState());
            m.put(o.offset(14, fy, 3), Blocks.BARREL.defaultBlockState());
            m.put(o.offset(15, fy, 3), Blocks.LECTERN.defaultBlockState());
            m.put(o.offset(16, fy, 3), Blocks.CHEST.defaultBlockState());
            m.put(o.offset(17, fy, 3), Blocks.BOOKSHELF.defaultBlockState());
        }
        BlockState lamp = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
        int[][] lp = {{5, 5}, {15, 5}, {5, 15}, {15, 15}, {10, 10}};
        for (int y : new int[]{3, 8, 13}) for (int[] p : lp) m.put(o.offset(p[0], y, p[1]), lamp);

        for (int x = 9; x <= 11; x++) for (int y = 0; y <= 2; y++) m.put(o.offset(x, y, 0), AIR);
        return toPlan(m);
    }

    // ---------- дома ----------
    /** Левые верхние углы участков 7x7 относительно центра деревни (вне офиса, бункера и забора). */
    public static final int[][] HOUSE_SLOTS = {{-25, -25}, {-16, -25}, {-7, -25}, {-25, -16}, {-16, -16}, {-7, -16},
            {-25, -7}, {-16, -7}, {15, -1}, {15, 8}, {15, 17}};

    public static Plan house(BlockPos o) {
        Map<BlockPos, BlockState> m = new LinkedHashMap<>();
        BlockState cob = Blocks.COBBLESTONE.defaultBlockState();
        BlockState plank = Blocks.OAK_PLANKS.defaultBlockState();
        BlockState log = Blocks.OAK_LOG.defaultBlockState();
        BlockState pane = Blocks.GLASS_PANE.defaultBlockState();
        for (int y = -3; y <= -1; y++) for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) m.put(o.offset(x, y, z), y == -1 ? plank : cob);
        for (int y = 0; y <= 6; y++) for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) m.put(o.offset(x, y, z), AIR);
        for (int y = 0; y <= 3; y++) for (int x = 0; x <= 6; x++) for (int z = 0; z <= 6; z++) {
            if (x != 0 && x != 6 && z != 0 && z != 6) continue;
            boolean corner = (x == 0 || x == 6) && (z == 0 || z == 6);
            m.put(o.offset(x, y, z), corner ? log : (y == 0 ? cob : plank));
        }
        int[][] win = {{0, 2}, {0, 4}, {6, 2}, {6, 4}, {2, 6}, {4, 6}};
        for (int[] w : win) m.put(o.offset(w[0], 2, w[1]), pane);
        BlockState dl = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        m.put(o.offset(3, 0, 0), dl);
        m.put(o.offset(3, 1, 0), dl.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        for (int k = 0; k <= 2; k++) {
            for (int x = k; x <= 6 - k; x++) for (int z = k; z <= 6 - k; z++) {
                if (x != k && x != 6 - k && z != k && z != 6 - k) continue;
                Direction d = x == k ? Direction.EAST : x == 6 - k ? Direction.WEST : z == k ? Direction.SOUTH : Direction.NORTH;
                m.put(o.offset(x, 4 + k, z), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, d));
            }
        }
        m.put(o.offset(3, 7, 3), plank);
        for (int x : new int[]{1, 5}) {
            BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
            m.put(o.offset(x, 0, 4), bed.setValue(BedBlock.PART, BedPart.FOOT));
            m.put(o.offset(x, 0, 5), bed.setValue(BedBlock.PART, BedPart.HEAD));
        }
        m.put(o.offset(3, 0, 5), Blocks.CRAFTING_TABLE.defaultBlockState());
        m.put(o.offset(3, 1, 5), Blocks.LANTERN.defaultBlockState());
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
