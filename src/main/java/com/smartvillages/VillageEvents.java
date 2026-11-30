package com.smartvillages;

import com.smartvillages.VillageData.Village;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.Container;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.*;

public class VillageEvents {
    private static final int NONE = VillageData.NONE;
    private static final Logger LOG = LogUtils.getLogger();
    private final Map<String, Blueprints.Plan> plans = new HashMap<>();
    private final List<Chat> chats = new ArrayList<>();
    private final Map<UUID, Long> chestCd = new HashMap<>();
    private record Chat(long due, BlockPos pos, Component msg) {}

    private static final String[] NAMES = {"Иван", "Пётр", "Степан", "Олег", "Борис", "Фёдор", "Ярослав", "Глеб", "Тимур",
            "Мария", "Анна", "Ольга", "Вера", "Зоя", "Лада", "Нина", "Роман", "Семён", "Алексей", "Дарья"};

    // =================== главный цикл ===================
    @SubscribeEvent
    public void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
        if (level.getGameTime() % 10 == 1) { try { ironDoors(level); } catch (Throwable ex) { LOG.error("SmartVillages ironDoors", ex); } }
        if (level.dimension() != Level.OVERWORLD) return;
        long t = level.getGameTime();
        VillageData data = VillageData.get(level);
        if (t % 100 == 7) { try { discover(level, data); } catch (Throwable ex) { LOG.error("SmartVillages discover", ex); } }
        if (t % 20 == 3) {
            for (Village v : data.villages) { try { tickVillage(level, v, t); } catch (Throwable ex) { LOG.error("SmartVillages tickVillage", ex); } }
            data.setDirty();
        }
        if (t % 10 == 2) for (Village v : data.villages) { try { buildTick(level, v, t); } catch (Throwable ex) { LOG.error("SmartVillages build", ex); } }
        if (t % 10 == 5) for (Village v : data.villages) { if (v.abandoned) continue; try { soldiers(level, v, t); } catch (Throwable ex) { LOG.error("SmartVillages soldiers", ex); } }
        Iterator<Chat> it = chats.iterator();
        while (it.hasNext()) {
            Chat c = it.next();
            if (t >= c.due) { sendNear(level, c.pos, c.msg); it.remove(); }
        }
    }

    // =================== создание деревень ===================
    private void discover(ServerLevel level, VillageData data) {
        for (Villager vl : level.getEntities(EntityTypeTest.forClass(Villager.class), x -> x.isAlive())) {
            if (vl.getPersistentData().getBoolean("sv_named")) continue;
            nameIt(vl);
            Village home = null;
            double best = 90 * 90;
            for (Village v : data.villages) {
                double dx = v.center.getX() - vl.getX(), dz = v.center.getZ() - vl.getZ();
                double d = dx * dx + dz * dz;
                if (d < best) { best = d; home = v; }
            }
            if (home == null && !vl.isBaby()) found(level, data, vl.blockPosition());
        }
    }

    private void found(ServerLevel level, VillageData data, BlockPos p) {
        Village v = new Village();
        v.center = p;
        v.surfaceY = p.getY();
        data.villages.add(v);
        BlockPos cp = surface(level, p.getX() + 2, p.getZ());
        v.chest = cp;
        if (!chests(level, v).isEmpty()) {
            deposit(level, v, new ItemStack(Items.BREAD, 16));
            deposit(level, v, new ItemStack(Items.COOKED_BEEF, 8));
            deposit(level, v, new ItemStack(Items.CARROT, 16));
            deposit(level, v, new ItemStack(Items.TORCH, 16));
            deposit(level, v, new ItemStack(Items.COAL, 8));
            deposit(level, v, new ItemStack(Items.IRON_INGOT, 6));
            deposit(level, v, new ItemStack(Items.COBBLESTONE, 32));
            deposit(level, v, new ItemStack(Items.OAK_LOG, 16));
            deposit(level, v, new ItemStack(Items.ARROW, 16));
            deposit(level, v, new ItemStack(Items.STONE_PICKAXE));
            deposit(level, v, new ItemStack(Items.STONE_AXE));
            deposit(level, v, new ItemStack(Items.WHITE_WOOL, 4));
            deposit(level, v, new ItemStack(Items.LEATHER, 4));
            deposit(level, v, new ItemStack(Items.PAPER, 8));
        }
        int have = level.getEntitiesOfClass(Villager.class, box(v, 40), Entity::isAlive).size();
        VillagerProfession[] starters = {VillagerProfession.MASON, VillagerProfession.FARMER, VillagerProfession.BUTCHER,
                VillagerProfession.TOOLSMITH, VillagerProfession.WEAPONSMITH, VillagerProfession.FLETCHER, VillagerProfession.ARMORER,
                VillagerProfession.FISHERMAN, VillagerProfession.CLERIC, VillagerProfession.SHEPHERD};
        for (int i = have; i < 10; i++) {
            int x = p.getX() + level.random.nextInt(-5, 6), z = p.getZ() + level.random.nextInt(-5, 6);
            Villager nv = spawnVillager(level, surface(level, x, z), false);
            if (nv != null && i - have < starters.length) setProf(nv, starters[i - have]);
        }
        say(level, p, "Основана новая деревня! Жителей: 10. Скоро они начнут строить забор.");
    }

    private Villager spawnVillager(ServerLevel level, BlockPos p, boolean baby) {
        Villager v = EntityType.VILLAGER.create(level);
        if (v == null) return null;
        v.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, level.random.nextFloat() * 360F, 0);
        v.finalizeSpawn(level, level.getCurrentDifficultyAt(p), MobSpawnType.STRUCTURE, null);
        if (baby) v.setAge(-24000);
        nameIt(v);
        level.addFreshEntityWithPassengers(v);
        return v;
    }

    private void nameIt(Villager v) {
        v.getPersistentData().putBoolean("sv_named", true);
        v.setCustomName(Component.literal(NAMES[v.getRandom().nextInt(NAMES.length)]));
        v.setCustomNameVisible(false);
    }

    // =================== тик деревни ===================
    private void tickVillage(ServerLevel level, Village v, long t) {
        BlockPos c = v.center;
        if (!level.hasChunksAt(c.offset(-32, 0, -32), c.offset(32, 0, 32))) return;
        List<Villager> vs = level.getEntitiesOfClass(Villager.class, box(v, 40), Entity::isAlive);
        int pop = vs.size();

        if (pop == 0) {
            if (v.hadVillagers && !v.abandoned && ++v.zeroChecks >= 3) {
                v.abandoned = true;
                v.siege = false; v.evac = false;
                abandon(level, v);
            }
            return;
        }
        v.zeroChecks = 0;
        v.hadVillagers = true;
        v.abandoned = false;
        long sec = t / 20;

        List<Villager> adults = vs.stream().filter(x -> !x.isBaby()).toList();
        List<Villager> soldiers = adults.stream().filter(VillageEvents::isSoldier).toList();
        List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class, box(v, 44), x -> x instanceof Enemy && x.isAlive());

        // --- осада и эвакуация ---
        if (!v.siege && enemies.size() >= 3) {
            v.siege = true;
            v.armyStart = soldiers.size();
            v.threshold = 0.30F + level.random.nextFloat() * 0.10F;
            v.calm = 0;
            say(level, c, "Нападение монстров! Армия, к оружию!");
        }
        if (v.evac && !v.siege) v.evac = false;
        if (v.siege) {
            if (enemies.isEmpty()) {
                if (++v.calm >= 10) {
                    v.siege = false;
                    if (v.evac) say(level, c, "Опасность миновала. Жители выходят из бункера.");
                    v.evac = false;
                }
            } else v.calm = 0;
            if (!v.evac && v.bunkerDone) {
                int lost = v.armyStart - soldiers.size();
                if (lost >= Math.ceil(v.armyStart * v.threshold)) {
                    v.evac = true;
                    say(level, c, "Армия потеряла " + (int) (v.threshold * 100) + "%+ бойцов! Все здоровые жители — в бункер!");
                }
            }
        }
        if (v.bunkerDone && v.bunkerY != NONE) bunkerLogic(level, v, vs, enemies);

        if (!v.siege) assignSoldiers(adults, soldiers, Math.max(2, adults.size() / 4));
        autoJobs(v, adults, sec);
        v.pop = pop;
        jobs(level, v, adults, t);
        List<Container> store = chests(level, v);
        for (Villager x : vs) hunger(level, v, x, store, t);

        // --- рождение детей ---
        if (sec % 30 == 0 && !v.siege && adults.size() >= 2 && pop < 80 && takeFood(level, v, 3)) {
            Villager par = adults.get(level.random.nextInt(adults.size()));
            Villager baby = spawnVillager(level, par.blockPosition(), true);
            if (baby != null) {
                assignNeeded(baby, vs, level.random);
                say(level, c, "В деревне родился ребёнок! Жителей: " + (pop + 1));
            }
        }
        // --- разговоры ---
        if (sec % 8 == 0 && vs.size() >= 2 && level.random.nextFloat() < 0.7F) chat(level, v, vs, pop, t);
    }

    // =================== постройка: блок за блоком руками каменщиков ===================
    private boolean stepped;
    private record Task(BlockPos pos, BlockState st, Runnable commit) {}

    /** Раз в полсекунды каждый каменщик ставит ОДИН блок (в руке виден этот блок) или ломает препятствие. */
    private void buildTick(ServerLevel level, Village v, long t) {
        if (v.siege || v.abandoned || v.pop == 0) return;
        List<Villager> masons = level.getEntitiesOfClass(Villager.class, box(v, 40), x -> x.isAlive() && !x.isBaby() && prof(x).equals("mason"));
        for (Villager m : masons) {
            Task task = nextTask(level, v);
            if (task == null) break;
            v.lastBuild = t;
            BlockPos p = task.pos();
            CompoundTag d = m.getPersistentData();
            if (m.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) > 400) {
                // слишком далеко — идём к месту стройки, а если застряли, переносимся рядом
                walk(m, p.above(), 0.8F);
                int stall = d.getInt("sv_st") + 1;
                d.putInt("sv_st", stall);
                if (stall > 40) {
                    d.putInt("sv_st", 0);
                    BlockPos g = surface(level, p.getX(), p.getZ());
                    m.teleportTo(g.getX() + 0.5, g.getY(), g.getZ() + 0.5);
                }
                continue;
            }
            d.putInt("sv_st", 0);
            m.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
            BlockState cur = level.getBlockState(p);
            if (!cur.isAir() && !cur.canBeReplaced() && cur.getDestroySpeed(level, p) >= 0) {
                // препятствие (дерево, камень, лист...) — ломаем как игрок, блок ставим следующим ходом
                setHandItem(m, new ItemStack(Items.IRON_PICKAXE));
                level.destroyBlock(p, true);
                m.swing(InteractionHand.MAIN_HAND);
                continue;
            }
            Item it = task.st().getBlock().asItem();
            setHandItem(m, new ItemStack(it == Items.AIR ? Items.IRON_PICKAXE : it));
            level.setBlock(p, task.st(), 3);
            m.swing(InteractionHand.MAIN_HAND);
            level.playSound(null, p, task.st().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.8F, 1F);
            task.commit().run();
        }
    }

    private static void setHandItem(Villager m, ItemStack stack) {
        if (!m.getMainHandItem().is(stack.getItem())) {
            m.setItemSlot(EquipmentSlot.MAINHAND, stack);
            m.setDropChance(EquipmentSlot.MAINHAND, 0F);
        }
    }

    private Task nextTask(ServerLevel level, Village v) {
        for (int guard = 0; guard < 40; guard++) {
            stepped = false;
            Task t = pickTask(level, v);
            if (t != null) return t;
            if (!stepped) return null;
        }
        return null;
    }

    private Task pickTask(ServerLevel level, Village v) {
        // дом на каждых двух жителей, плюс ещё один дом, когда жителей 15 (вместо офиса)
        int wantHouses = Math.min(Blueprints.SLOTS.length, (v.pop + 1) / 2 + (v.pop >= 15 ? 1 : 0));
        if (v.houses < wantHouses) return houseTask(level, v);
        if (!v.fenceDone) return fenceTask(level, v);
        if (v.pop >= 30 && !v.bunkerDone) return bunkerTask(level, v);
        return null;
    }

    /** Случайные места: участки перемешаны по зерну деревни. */
    private static int slotOf(Village v, int n) {
        int len = Blueprints.SLOTS.length;
        int[] perm = new int[len];
        for (int i = 0; i < len; i++) perm[i] = i;
        java.util.Random r = new java.util.Random(v.center.asLong());
        for (int i = len - 1; i > 0; i--) { int j = r.nextInt(i + 1); int tmp = perm[i]; perm[i] = perm[j]; perm[j] = tmp; }
        return perm[n % len];
    }

    private Task houseTask(ServerLevel level, Village v) {
        int n = v.houses;
        int[] cell = Blueprints.SLOTS[slotOf(v, n)];
        BlockPos c0 = v.center.offset(cell[0], 0, cell[1]);
        if (!level.hasChunkAt(c0.offset(5, 0, 5))) return null;
        if (v.houseY == NONE) {
            v.houseY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c0.getX() + 5, c0.getZ() + 5);
            v.houseIdx = 0;
            if (n == 0) say(level, v.center, "Жители начали строить дома — блок за блоком!");
        }
        BlockPos o = new BlockPos(c0.getX() + 1, v.houseY, c0.getZ() + 1);
        int variant = new java.util.Random(v.center.asLong() * 31L + n).nextInt(Blueprints.HOUSE_VARIANTS);
        String key = v.center.asLong() + "h" + n;
        Blueprints.Plan plan = plans.computeIfAbsent(key, k -> Blueprints.house(o, variant));
        int idx = v.houseIdx, scans = 0;
        while (idx < plan.pos().length && scans++ < 4000) {
            BlockPos p = plan.pos()[idx];
            if (!level.hasChunkAt(p)) { v.houseIdx = idx; return null; }
            if (level.getBlockState(p) != plan.st()[idx]) {
                v.houseIdx = idx;
                final int at = idx;
                return new Task(p, plan.st()[idx], () -> v.houseIdx = at + 1);
            }
            idx++;
        }
        v.houseIdx = idx;
        if (idx >= plan.pos().length) {
            plans.remove(key);
            v.houses++;
            v.houseIdx = 0;
            v.houseY = NONE;
            stepped = true;
            say(level, v.center, "Построен дом №" + v.houses + ".");
        }
        return null;
    }

    private static int groundY(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        while (y > level.getMinBuildHeight() + 1) {
            BlockState b = level.getBlockState(new BlockPos(x, y - 1, z));
            if (b.is(BlockTags.WALLS) || b.is(Blocks.STONE_BRICKS) || b.is(Blocks.STONE_BRICK_SLAB) || b.is(Blocks.IRON_DOOR)) y--; else break;
        }
        return y;
    }

    /** Забор из каменных стен по периметру + 4 каменных ворот (арка из кирпича, железные створки открывают только жители). */
    private Task fenceTask(ServerLevel level, Village v) {
        int R = Blueprints.R, total = 8 * R, scans = 0;
        BlockState wallState = Blocks.STONE_BRICK_WALL.defaultBlockState();
        while (v.fenceIdx < total && scans++ < 800) {
            int i = v.fenceIdx, off = i % (2 * R);
            BlockPos g = Blueprints.ring(v.center, R, i);
            if (!level.hasChunkAt(g)) return null;
            if (Math.abs(off - R) <= 2) { v.fenceIdx++; continue; } // место под ворота
            int y = groundY(level, g.getX(), g.getZ());
            BlockPos p = new BlockPos(g.getX(), y, g.getZ());
            if (level.getBlockState(p).is(Blocks.STONE_BRICK_WALL)) { v.fenceIdx++; continue; }
            if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
                final int at = i;
                return new Task(p, wallState, () -> v.fenceIdx = at + 1);
            }
            v.fenceIdx++;
        }
        if (v.fenceIdx < total) return null;

        Blueprints.Plan gx = plans.computeIfAbsent("gateX", k -> Blueprints.gate(true));
        Blueprints.Plan gz = plans.computeIfAbsent("gateZ", k -> Blueprints.gate(false));
        int len = gx.pos().length;
        while (v.fenceIdx < total + 4 * len) {
            int gi = v.fenceIdx - total, side = gi / len, k = gi % len;
            Blueprints.Plan pl = side % 2 == 0 ? gx : gz;
            BlockPos g = Blueprints.ring(v.center, R, side * 2 * R + R);
            if (!level.hasChunkAt(g)) return null;
            int y = groundY(level, g.getX(), g.getZ());
            BlockPos rel = pl.pos()[k];
            BlockPos p = new BlockPos(g.getX() + rel.getX(), y + rel.getY(), g.getZ() + rel.getZ());
            if (level.getBlockState(p) != pl.st()[k]) {
                final int at = v.fenceIdx;
                return new Task(p, pl.st()[k], () -> v.fenceIdx = at + 1);
            }
            v.fenceIdx++;
        }
        v.fenceDone = true;
        stepped = true;
        say(level, v.center, "Забор с каменными воротами готов!");
        return null;
    }

    private Task bunkerTask(ServerLevel level, Village v) {
        if (v.bunkerY == NONE) {
            BlockPos probe = Blueprints.bunkerOrigin(v.center, 0);
            if (!level.hasChunkAt(probe)) return null;
            v.bunkerY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe.getX(), probe.getZ());
            v.bunkerD = Blueprints.depthFor(v.bunkerY, level.getMinBuildHeight());
            say(level, v.center, "Нас 30! Жители начали копать и строить бетонный бункер.");
        }
        BlockPos o = Blueprints.bunkerOrigin(v.center, v.bunkerY);
        int dep = v.bunkerD;
        String key = v.center.asLong() + "b";
        Blueprints.Plan plan = plans.computeIfAbsent(key, k -> Blueprints.bunker(o, dep));
        int idx = v.bunkerIdx, scans = 0;
        while (idx < plan.pos().length && scans++ < 6000) {
            BlockPos p = plan.pos()[idx];
            if (!level.hasChunkAt(p)) { v.bunkerIdx = idx; return null; }
            if (level.getBlockState(p) != plan.st()[idx]) {
                v.bunkerIdx = idx;
                final int at = idx;
                return new Task(p, plan.st()[idx], () -> v.bunkerIdx = at + 1);
            }
            idx++;
        }
        v.bunkerIdx = idx;
        if (idx >= plan.pos().length) {
            v.bunkerDone = true;
            plans.remove(key);
            stepped = true;
            if (level.getBlockEntity(Blueprints.bunkerChest(o, dep)) instanceof ChestBlockEntity ch) {
                ch.setItem(0, new ItemStack(Items.POTATO, 64));
                ch.setItem(1, new ItemStack(Items.POTATO, 64));
            }
            say(level, v.center, "Бункер готов! Серый бетон, проход 5x5, 32 кровати, 2 стака картошки.");
        }
        return null;
    }

    /** У каждого взрослого жителя есть работа. Профессии могут повторяться (рабочий блок не нужен). */
    private void autoJobs(Village v, List<Villager> adults, long sec) {
        if (sec % 5 != 0 || v.siege) return;
        List<Villager> jobless = adults.stream().filter(x -> (prof(x).equals("none") || prof(x).equals("nitwit")) && !isSoldier(x)).toList();
        if (jobless.isEmpty()) return;
        int pop = adults.size();
        VillagerProfession[] profs = {VillagerProfession.MASON, VillagerProfession.FARMER, VillagerProfession.BUTCHER, VillagerProfession.TOOLSMITH,
                VillagerProfession.WEAPONSMITH, VillagerProfession.FLETCHER, VillagerProfession.ARMORER, VillagerProfession.FISHERMAN,
                VillagerProfession.SHEPHERD, VillagerProfession.CLERIC, VillagerProfession.LIBRARIAN, VillagerProfession.CARTOGRAPHER,
                VillagerProfession.LEATHERWORKER};
        int[] target = {Math.max(4, pop / 6), Math.max(2, pop / 5), Math.max(1, pop / 10), Math.max(1, pop / 10),
                Math.max(1, pop / 8), Math.max(1, pop / 8), Math.max(1, pop / 10), Math.max(1, pop / 12),
                1, Math.max(1, pop / 12), 1, 1, 1};
        int[] have = new int[profs.length];
        for (Villager a : adults) for (int i = 0; i < profs.length; i++) if (a.getVillagerData().getProfession() == profs[i]) have[i]++;
        for (Villager jl : jobless) {
            int best = 0;
            double bestR = 1e9;
            for (int i = 0; i < profs.length; i++) {
                double r = have[i] / (double) target[i];
                if (r < bestR) { bestR = r; best = i; }
            }
            setProf(jl, profs[best]);
            have[best]++;
        }
    }

    // =================== профессии ===================
    private void jobs(ServerLevel level, Village v, List<Villager> adults, long t) {
        long sec = t / 20;
        List<Animal> animals = animals(level, v);
        for (Villager a : adults) {
            if (isSoldier(a)) continue;
            switch (prof(a)) {
                case "farmer" -> { if (sec % 30 == 0) farm(level, v, animals); }
                case "shepherd" -> {
                    if (sec % 15 == 0) breed(animals, Sheep.class);
                    if (sec % 45 == 0) deposit(level, v, new ItemStack(Items.WHITE_WOOL, 3));
                }
                case "librarian" -> { if (sec % 60 == 0) deposit(level, v, level.random.nextInt(4) == 0 ? new ItemStack(Items.BOOK) : new ItemStack(Items.PAPER, 4)); }
                case "cartographer" -> { if (sec % 60 == 0) deposit(level, v, new ItemStack(Items.PAPER, 3)); }
                case "leatherworker" -> { if (sec % 60 == 0) deposit(level, v, new ItemStack(Items.LEATHER, 2)); }
                case "mason" -> {
                    if (sec % 60 == 0) deposit(level, v, new ItemStack(Items.STONE_BRICKS, 8));
                    if (t - v.lastBuild > 40 && !a.getMainHandItem().isEmpty()) a.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                }
                case "butcher" -> butcher(level, v, a, animals, t);
                case "fisherman" -> { if (sec % 40 == 0) { deposit(level, v, new ItemStack(Items.COOKED_COD, 2)); if (level.random.nextInt(3) == 0) deposit(level, v, new ItemStack(Items.STRING, 2)); } }
                case "cleric" -> { if (sec % 5 == 0) heal(level, a); }
                case "toolsmith" -> { miner(level, v, a, sec); }
                case "fletcher" -> { if (sec % 60 == 0) deposit(level, v, new ItemStack(Items.ARROW, 8)); }
                case "weaponsmith" -> { if (sec % 120 == 0) deposit(level, v, new ItemStack(Items.IRON_SWORD)); }
                case "armorer" -> { if (sec % 120 == 0) deposit(level, v, new ItemStack(Items.IRON_HELMET)); }
                default -> {}
            }
        }
    }

    private List<Animal> animals(ServerLevel level, Village v) {
        return level.getEntitiesOfClass(Animal.class, box(v, 36),
                a -> a.isAlive() && (a instanceof Cow || a instanceof Sheep || a instanceof Pig || a instanceof Chicken));
    }

    private void breed(List<Animal> all, Class<? extends Animal> cls) {
        if (all.stream().filter(cls::isInstance).count() >= 6) return;
        List<Animal> ready = all.stream().filter(cls::isInstance).filter(x -> x.getAge() == 0 && !x.isInLove()).toList();
        if (ready.size() >= 2) { ready.get(0).setInLove(null); ready.get(1).setInLove(null); }
    }

    private void farm(ServerLevel level, Village v, List<Animal> animals) {
        ItemStack[] crops = {new ItemStack(Items.BREAD, 3), new ItemStack(Items.CARROT, 4), new ItemStack(Items.BAKED_POTATO, 3)};
        deposit(level, v, crops[level.random.nextInt(crops.length)]);
        if (animals.size() < 2) {
            BlockPos p = surface(level, v.center.getX() + level.random.nextInt(-8, 9), v.center.getZ() + level.random.nextInt(-8, 9));
            EntityType.COW.spawn(level, p, MobSpawnType.EVENT);
            EntityType.COW.spawn(level, p.east(), MobSpawnType.EVENT);
            return;
        }
        if (animals.size() < 18) {
            breed(animals, Cow.class); breed(animals, Pig.class); breed(animals, Sheep.class); breed(animals, Chicken.class);
        }
    }

    private void butcher(ServerLevel level, Village v, Villager b, List<Animal> animals, long t) {
        if (animals.size() <= 8) return;
        Animal best = null; long bestCnt = -1; double bestD = 1e9;
        for (Animal an : animals) {
            if (an.isBaby()) continue;
            long cnt = animals.stream().filter(o -> o.getType() == an.getType()).count();
            double d = b.distanceToSqr(an);
            if (cnt > bestCnt || (cnt == bestCnt && d < bestD)) { best = an; bestCnt = cnt; bestD = d; }
        }
        if (best == null) return;
        if (bestD > 6) { walkEntity(b, best, 0.65F); return; }
        if (t - v.lastCull < 100) return;
        v.lastCull = t;
        b.swing(InteractionHand.MAIN_HAND);
        best.hurt(level.damageSources().mobAttack(b), 100F);
        for (ItemEntity ie : level.getEntitiesOfClass(ItemEntity.class, best.getBoundingBox().inflate(3))) {
            ItemStack s = ie.getItem();
            if (s.has(DataComponents.FOOD) && deposit(level, v, s.copy())) ie.discard();
        }
    }

    private void heal(ServerLevel level, Villager cleric) {
        AABB b = cleric.getBoundingBox().inflate(8);
        for (LivingEntity l : level.getEntitiesOfClass(LivingEntity.class, b,
                x -> (x instanceof Villager || x instanceof Player) && x.isAlive() && x.getHealth() < x.getMaxHealth())) {
            l.heal(2F);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, l.getX(), l.getY() + 1, l.getZ(), 4, 0.3, 0.3, 0.3, 0);
        }
    }


    // =================== профессии: помощники и шахтёр ===================
    private static void setProf(Villager v, VillagerProfession p) {
        v.setVillagerData(v.getVillagerData().setProfession(p).setLevel(1));
        v.setVillagerXp(1); // без опыта ваниль сбросит профессию, если нет рабочего блока
    }

    private void assignNeeded(Villager baby, List<Villager> vs, RandomSource r) {
        Object[][] quota = {{VillagerProfession.MASON, 4}, {VillagerProfession.FARMER, 2}, {VillagerProfession.BUTCHER, 1},
                {VillagerProfession.TOOLSMITH, 1}, {VillagerProfession.WEAPONSMITH, 1}, {VillagerProfession.FLETCHER, 1},
                {VillagerProfession.ARMORER, 1}, {VillagerProfession.FISHERMAN, 1}, {VillagerProfession.CLERIC, 1}, {VillagerProfession.SHEPHERD, 1}};
        for (Object[] q : quota) {
            VillagerProfession pr = (VillagerProfession) q[0];
            long have = vs.stream().filter(x -> x.getVillagerData().getProfession() == pr).count();
            if (have < (int) q[1]) { setProf(baby, pr); return; }
        }
    }

    /** Шахтёр: ходит к общему сундуку и приносит руду. */
    private void miner(ServerLevel level, Village v, Villager m, long sec) {
        if (!m.getMainHandItem().is(Items.IRON_PICKAXE)) {
            m.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE));
            m.setDropChance(EquipmentSlot.MAINHAND, 0F);
        }
        if (sec % 15 != 0) return;
        RandomSource r = level.random;
        int roll = r.nextInt(100);
        ItemStack s = roll < 50 ? new ItemStack(Items.COBBLESTONE, 8 + r.nextInt(9))
                : roll < 70 ? new ItemStack(Items.COAL, 3 + r.nextInt(4))
                : roll < 84 ? new ItemStack(Items.RAW_IRON, 2 + r.nextInt(3))
                : roll < 91 ? new ItemStack(Items.RAW_COPPER, 2 + r.nextInt(4))
                : roll < 95 ? new ItemStack(Items.RAW_GOLD, 1 + r.nextInt(2))
                : roll < 98 ? new ItemStack(Items.REDSTONE, 3 + r.nextInt(4))
                : roll < 99 ? new ItemStack(Items.LAPIS_LAZULI, 2 + r.nextInt(3))
                : new ItemStack(Items.DIAMOND, 1);
        if (v.chest != null) walk(m, v.chest.above(), 0.6F);
        m.swing(InteractionHand.MAIN_HAND);
        deposit(level, v, s);
    }


    // =================== голод ===================
    private static boolean goodFood(ItemStack s) {
        return !s.isEmpty() && s.has(DataComponents.FOOD) && !s.is(Items.ROTTEN_FLESH) && !s.is(Items.POISONOUS_POTATO)
                && !s.is(Items.PUFFERFISH) && !s.is(Items.SPIDER_EYE) && !s.is(Items.GOLDEN_APPLE) && !s.is(Items.ENCHANTED_GOLDEN_APPLE);
    }

    private boolean eatFrom(ServerLevel level, Villager vl, List<Container> cs) {
        for (Container c : cs) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack st = c.getItem(i);
                if (!goodFood(st)) continue;
                st.shrink(1);
                c.setChanged();
                vl.heal(1F);
                level.playSound(null, vl.blockPosition(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL, 0.8F, 1F);
                return true;
            }
        }
        return false;
    }

    /** Взрослые едят 3 раза в день, дети — 2. Без еды копится голод, потом жители медленно умирают. */
    private void hunger(ServerLevel level, Village v, Villager vl, List<Container> store, long t) {
        CompoundTag d = vl.getPersistentData();
        long day = level.getDayTime() / 24000L, dt = level.getDayTime() % 24000L;
        int[] win = vl.isBaby() ? new int[]{2000, 10000} : new int[]{1000, 7000, 12000};
        if (!d.contains("sv_day")) { d.putLong("sv_day", day); d.putInt("sv_mask", 0); }
        if (d.getLong("sv_day") != day) {
            int missed = Math.max(0, win.length - Integer.bitCount(d.getInt("sv_mask")));
            if (missed > 0) d.putInt("sv_hunger", Math.min(12, d.getInt("sv_hunger") + missed));
            d.putLong("sv_day", day);
            d.putInt("sv_mask", 0);
        }
        int hunger = d.getInt("sv_hunger"), mask = d.getInt("sv_mask");

        // постепенная смерть от голода
        if (hunger >= 3 && t - d.getLong("sv_hdmg") >= 400) {
            d.putLong("sv_hdmg", t);
            vl.hurt(level.damageSources().starve(), 1F);
        }

        int slot = -1;
        for (int i = 0; i < win.length; i++) if (dt >= win[i] && (mask & (1 << i)) == 0) { slot = i; break; }
        boolean extra = slot < 0 && hunger > 0 && t - d.getLong("sv_xt") >= 2400; // дополнительный приём пищи, чтобы оправиться
        if ((slot < 0 && !extra) || vl.isSleeping()) return;

        List<Container> src;
        BlockPos target;
        BlockPos o = v.bunkerDone && v.bunkerY != NONE ? Blueprints.bunkerOrigin(v.center, v.bunkerY) : null;
        if (o != null && Blueprints.inBunker(o, v.bunkerD, vl.blockPosition())) {
            src = new ArrayList<>();
            BlockPos cp = Blueprints.bunkerChest(o, v.bunkerD);
            if (level.getBlockEntity(cp) instanceof ChestBlockEntity ch) src.add(ch);
            target = cp;
        } else {
            if (v.evac || v.siege || v.chest == null) return;
            src = store;
            target = v.chest;
        }
        if (vl.distanceToSqr(target.getX() + 0.5, target.getY(), target.getZ() + 0.5) > 36) {
            walk(vl, target.above(), 0.6F);
            return;
        }
        if (eatFrom(level, vl, src)) {
            if (slot >= 0) d.putInt("sv_mask", mask | (1 << slot)); else d.putLong("sv_xt", t);
            d.putInt("sv_hunger", Math.max(0, hunger - 1));
        }
    }

    // =================== армия ===================
    private void assignSoldiers(List<Villager> adults, List<Villager> soldiers, int want) {
        if (soldiers.size() >= want) return;
        List<Villager> cand = new ArrayList<>();
        for (Villager a : adults) if (!isSoldier(a) && rank(prof(a)) < 9) cand.add(a);
        cand.sort(Comparator.comparingInt(a -> rank(prof(a))));
        long bows = soldiers.stream().filter(s -> "bow".equals(s.getPersistentData().getString("sv_weapon"))).count();
        int have = soldiers.size();
        for (Villager a : cand) {
            if (have >= want) break;
            boolean bow = bows * 2 <= (have - bows);
            if (bow) bows++;
            a.getPersistentData().putBoolean("sv_soldier", true);
            a.getPersistentData().putString("sv_weapon", bow ? "bow" : "sword");
            ensureWeapon(a);
            have++;
        }
    }

    private static int rank(String p) {
        return switch (p) {
            case "weaponsmith" -> 0; case "armorer" -> 1; case "fletcher" -> 2;
            default -> 9; // безработные и остальные в армию не идут
        };
    }

    private static void ensureWeapon(Villager s) {
        boolean bow = "bow".equals(s.getPersistentData().getString("sv_weapon"));
        ItemStack w = bow ? new ItemStack(Items.BOW) : new ItemStack(Items.IRON_SWORD);
        if (!s.getMainHandItem().is(w.getItem())) {
            s.setItemSlot(EquipmentSlot.MAINHAND, w);
            s.setDropChance(EquipmentSlot.MAINHAND, 0F);
        }
    }

    private void soldiers(ServerLevel level, Village v, long t) {
        BlockPos c = v.center;
        if (!level.hasChunksAt(c.offset(-32, 0, -32), c.offset(32, 0, 32))) return;
        List<Villager> sol = level.getEntitiesOfClass(Villager.class, box(v, 40), x -> x.isAlive() && isSoldier(x));
        if (sol.isEmpty()) return;
        List<LivingEntity> en = level.getEntitiesOfClass(LivingEntity.class, box(v, 48), x -> x instanceof Enemy && x.isAlive());
        long tick = t / 10;
        for (Villager s : sol) {
            ensureWeapon(s);
            if (v.evac && healthy(s)) continue;
            LivingEntity target = null;
            double best = 22 * 22;
            for (LivingEntity m : en) { double d = s.distanceToSqr(m); if (d < best) { best = d; target = m; } }
            if (target == null) continue;
            s.getBrain().eraseMemory(MemoryModuleType.NEAREST_HOSTILE);
            s.getBrain().eraseMemory(MemoryModuleType.HURT_BY);
            s.getBrain().eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
            double d = Math.sqrt(best);
            s.getLookControl().setLookAt(target, 30F, 30F);
            if ("bow".equals(s.getPersistentData().getString("sv_weapon"))) {
                if (d <= 24 && s.hasLineOfSight(target)) { if (tick % 3 == 0) shoot(level, s, target); }
                else walkEntity(s, target, 0.75F);
            } else {
                if (d > 2.6) walkEntity(s, target, 0.75F);
                else if (tick % 2 == 0) { s.swing(InteractionHand.MAIN_HAND); target.hurt(level.damageSources().mobAttack(s), 6F); }
            }
        }
    }

    private void shoot(ServerLevel level, Villager s, LivingEntity target) {
        Arrow a = new Arrow(level, s, new ItemStack(Items.ARROW), s.getMainHandItem());
        double dx = target.getX() - s.getX(), dz = target.getZ() - s.getZ();
        double dy = target.getEyeY() - a.getY();
        double h = Math.sqrt(dx * dx + dz * dz);
        a.shoot(dx, dy + h * 0.2, dz, 1.6F, 6F);
        a.pickup = AbstractArrow.Pickup.DISALLOWED;
        level.playSound(null, s.blockPosition(), SoundEvents.SKELETON_SHOOT, SoundSource.NEUTRAL, 1F, 1F);
        level.addFreshEntity(a);
    }

    /** Стрелы жителей пролетают сквозь всё, кроме монстров. */
    @SubscribeEvent
    public void onProjectile(ProjectileImpactEvent e) {
        if (e.getProjectile() instanceof AbstractArrow a && a.getOwner() instanceof Villager
                && e.getRayTraceResult() instanceof EntityHitResult r && !(r.getEntity() instanceof Enemy)) {
            e.setCanceled(true);
        }
    }

    // =================== бункер ===================
    private void bunkerLogic(ServerLevel level, Village v, List<Villager> vs, List<LivingEntity> enemies) {
        BlockPos o = Blueprints.bunkerOrigin(v.center, v.bunkerY);
        int d = v.bunkerD;
        BlockPos outer = Blueprints.outerDoor(o, d), inner = Blueprints.innerDoor(o, d);
        BlockPos front = Blueprints.front(o), inside = Blueprints.inside(o, d);

        boolean openOuter = false, openInner = false;
        for (Villager x : vs) {
            BlockPos p = x.blockPosition();
            boolean ins = Blueprints.inBunker(o, d, p);
            if (v.evac) {
                if (!healthy(x)) continue;
                if (!ins) {
                    boolean closeToDoor = p.distSqr(front) < 100;
                    walk(x, closeToDoor ? inside : front, 0.95F);
                } else if (p.getX() < o.getX() + Blueprints.len(d) + 1) walk(x, inside, 0.9F);
                if (p.distSqr(outer) < 144 && noEnemy(enemies, outer, 49)) openOuter = true;
                if (p.distSqr(inner) < 144 && noEnemy(enemies, inner, 49)) openInner = true;
            } else if (ins) {
                walk(x, front, 0.8F);
                openOuter = true; openInner = true;
            }
        }
        if (v.evac || openOuter) {
            for (int dz = -2; dz <= 2; dz++) {
                setDoor(level, outer.offset(0, 0, dz), openOuter);
                setDoor(level, inner.offset(0, 0, dz), openInner);
            }
        }
    }

    private boolean noEnemy(List<LivingEntity> en, BlockPos p, int distSq) {
        for (LivingEntity e : en) if (e.blockPosition().distSqr(p) < distSq) return false;
        return true;
    }

    private void setDoor(ServerLevel level, BlockPos lower, boolean open) {
        BlockState s = level.getBlockState(lower);
        if (!s.is(Blocks.IRON_DOOR) || s.getValue(DoorBlock.OPEN) == open) return;
        level.setBlock(lower, s.setValue(DoorBlock.OPEN, open), 3);
        BlockState up = level.getBlockState(lower.above());
        if (up.is(Blocks.IRON_DOOR)) level.setBlock(lower.above(), up.setValue(DoorBlock.OPEN, open), 3);
        level.playSound(null, lower, open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1F, 1F);
    }

    private static boolean healthy(LivingEntity e) {
        return e.getHealth() >= e.getMaxHealth() && e.getActiveEffects().isEmpty();
    }


    // =================== железные двери: открывают только жители ===================
    private final Map<ResourceKey<Level>, Map<Long, Long>> openedDoors = new HashMap<>();

    private void ironDoors(ServerLevel level) {
        long t = level.getGameTime();
        Map<Long, Long> opened = openedDoors.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        Set<Long> locked = new HashSet<>();
        if (level.dimension() == Level.OVERWORLD) {
            for (Village v : VillageData.get(level).villages) {
                if (v.bunkerY == NONE) continue; // двери бункера управляются отдельно
                BlockPos o = Blueprints.bunkerOrigin(v.center, v.bunkerY);
                // двери бункера теперь открываются жителями так же, как все железные двери
            }
        }
        Set<Long> wanted = new HashSet<>(), checked = new HashSet<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (Villager vl : level.getEntities(EntityTypeTest.forClass(Villager.class), x -> x.isAlive())) {
            BlockPos b = vl.blockPosition();
            for (int dx = -4; dx <= 4; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -4; dz <= 4; dz++) {
                m.set(b.getX() + dx, b.getY() + dy, b.getZ() + dz);
                if (!level.hasChunkAt(m)) continue;
                BlockState s = level.getBlockState(m);
                if (!s.is(Blocks.IRON_DOOR) || s.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
                long key = m.asLong();
                if (locked.contains(key) || !checked.add(key)) continue;
                if (!enemyNear(level, m.immutable())) wanted.add(key);
            }
        }
        for (long key : wanted) {
            setDoor(level, BlockPos.of(key), true);
            opened.put(key, t);
        }
        Iterator<Map.Entry<Long, Long>> it = opened.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Long> en = it.next();
            BlockPos p = BlockPos.of(en.getKey());
            if (!level.hasChunkAt(p)) { it.remove(); continue; }
            boolean stale = !wanted.contains(en.getKey()) && t - en.getValue() >= 30;
            if (stale || enemyNear(level, p)) { setDoor(level, p, false); it.remove(); }
        }
    }

    /** Монстры рядом с дверью — дверь остаётся закрытой, внутрь они не попадут. */
    private boolean enemyNear(ServerLevel level, BlockPos p) {
        return !level.getEntitiesOfClass(LivingEntity.class, new AABB(p).inflate(3), x -> x instanceof Enemy && x.isAlive()).isEmpty();
    }

    // =================== заброшенная деревня ===================
    private void abandon(ServerLevel level, Village v) {
        say(level, v.center, "Все жители погибли... Деревня заброшена.");
        RandomSource r = level.random;
        for (int i = 0; i < 1800; i++) {
            int x = v.center.getX() + r.nextInt(-34, 35), z = v.center.getZ() + r.nextInt(-34, 35);
            BlockPos probe = new BlockPos(x, 64, z);
            if (!level.hasChunkAt(probe)) continue;
            int hy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos p = new BlockPos(x, hy + r.nextInt(-2, 10), z);
            BlockState s = level.getBlockState(p);
            if (s.is(BlockTags.IMPERMEABLE) || s.is(Blocks.GLASS_PANE) || s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.LANTERN)) {
                if (r.nextFloat() < 0.5F) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            } else if (s.is(Blocks.COBBLESTONE) && r.nextInt(3) == 0) {
                level.setBlock(p, Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 3);
            } else if (s.is(Blocks.STONE_BRICKS) && r.nextInt(3) == 0) {
                level.setBlock(p, Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), 3);
            } else if (s.isAir() && r.nextInt(6) == 0 && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
                level.setBlock(p, Blocks.COBWEB.defaultBlockState(), 3);
            }
        }
    }

    // =================== чат жителей ===================
    private void chat(ServerLevel level, Village v, List<Villager> vs, int pop, long t) {
        Villager a = vs.get(level.random.nextInt(vs.size()));
        Villager b = null; double best = 1e9;
        for (Villager o : vs) { if (o == a) continue; double d = a.distanceToSqr(o); if (d < best) { best = d; b = o; } }
        if (b == null) return;
        String first;
        if (a.getPersistentData().getInt("sv_hunger") >= 3) first = pick(level, "Я так голоден... в сундуке пусто.", "Мы голодаем! Нужна еда!", "Живот сводит, а еды нет...");
        else if (v.evac) first = pick(level, "Все в бункер!", "Быстрее, к железным дверям!", "Не отставайте!");
        else if (v.siege) first = pick(level, "Монстры у ворот!", "Армия, держим оборону!", "Не дайте им пройти!");
        else if (!v.fenceDone && level.random.nextInt(3) == 0) first = "Каменщики ещё достраивают забор по периметру.";
        else if (pop >= 30 && !v.bunkerDone && level.random.nextInt(3) == 0) first = "Бункер под землёй будет надёжнее любой стены.";
        else first = profLine(a, level.random);
        String reply = v.siege ? pick(level, "Я с тобой!", "Мы выстоим!", "Только бы не прорвались...")
                : pick(level, "Согласен.", "Да уж, точно.", "Хорошо сказано, сосед!", "Работы много, но мы справимся.", "Ха, верно подмечено.");
        long now = level.getGameTime();
        chats.add(new Chat(now, a.blockPosition(), line(a, first)));
        chats.add(new Chat(now + 50, b.blockPosition(), line(b, reply)));
    }

    private Component line(Villager a, String text) {
        String name = a.hasCustomName() ? a.getCustomName().getString() : "Житель";
        return Component.literal("<" + ru(prof(a)) + " " + name + "> ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal(text).withStyle(ChatFormatting.WHITE));
    }

    private String profLine(Villager a, RandomSource r) {
        if (isSoldier(a)) return pick(r, "Я на посту. Монстры не пройдут.", "Меч наточен, стрелы наготове.", "Ночью будьте осторожны.");
        return switch (prof(a)) {
            case "farmer" -> pick(r, "Урожай в этом году отличный!", "Скот размножается, мяса хватит всем.", "Я пополнил запасы в общем сундуке.");
            case "butcher" -> pick(r, "Скота стало многовато, займусь забоем.", "Свежее мясо уже в сундуке.");
            case "shepherd" -> pick(r, "Овечки жуют траву, шерсти будет много.", "Стадо растёт.");
            case "fisherman" -> pick(r, "Рыба сегодня клюёт отлично.", "Принёс свежий улов в сундук.");
            case "cleric" -> pick(r, "Если кто ранен — подходите, подлечу.", "Здоровье жителей — моя забота.");
            case "mason" -> pick(r, "Камень к камню — и построим город.", "Дом, забор, бункер — всё построим.");
            case "librarian" -> pick(r, "Записал в хронику: деревня растёт.", "Книг у нас скоро будет больше, чем жителей.");
            case "cartographer" -> pick(r, "Нарисовал карту окрестностей.", "За забором ещё много неизведанного.");
            case "toolsmith" -> pick(r, "Спустился в шахту — принёс руду в общий сундук.", "Кирка ещё крепкая, угля и железа хватит всем.", "В глубине видел блеск алмазов!");
            case "weaponsmith", "armorer", "fletcher" -> pick(r, "Оружие для армии — моя работа.", "Стрелы и клинки в порядке.");
            default -> pick(r, "Хороший сегодня день.", "Игрок нам друг — пусть берёт еду из сундуков.", "Когда нас станет больше, построим бункер.");
        };
    }

    private static String ru(String p) {
        return switch (p) {
            case "farmer" -> "Фермер"; case "butcher" -> "Мясник"; case "shepherd" -> "Пастух"; case "fisherman" -> "Рыбак";
            case "cleric" -> "Священник"; case "mason" -> "Каменщик"; case "librarian" -> "Библиотекарь";
            case "cartographer" -> "Картограф"; case "weaponsmith" -> "Оружейник"; case "armorer" -> "Бронник";
            case "toolsmith" -> "Шахтёр"; case "fletcher" -> "Лучник"; case "leatherworker" -> "Кожевник";
            case "nitwit" -> "Бездельник"; default -> "Житель";
        };
    }

    private static String pick(RandomSource r, String... s) { return s[r.nextInt(s.length)]; }
    private static String pick(ServerLevel l, String... s) { return pick(l.random, s); }

    // =================== уважение к игроку ===================
    @SubscribeEvent
    public void onChest(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getLevel() instanceof ServerLevel level) || e.getHand() != InteractionHand.MAIN_HAND) return;
        if (!(level.getBlockEntity(e.getPos()) instanceof ChestBlockEntity)) return;
        Player p = e.getEntity();
        long now = level.getGameTime();
        if (chestCd.getOrDefault(p.getUUID(), -9999L) > now - 600) return;
        for (Village v : VillageData.get(level).villages) {
            if (v.abandoned || v.center.distSqr(e.getPos()) > 48 * 48) continue;
            List<Villager> near = level.getEntitiesOfClass(Villager.class, new AABB(e.getPos()).inflate(20), Entity::isAlive);
            if (!near.isEmpty()) {
                chestCd.put(p.getUUID(), now);
                Villager a = near.get(0);
                chats.add(new Chat(now + 10, a.blockPosition(), line(a, "Бери еду, " + p.getName().getString() + "! Ты друг нашей деревни.")));
            }
            break;
        }
    }

    // =================== утилиты ===================
    private static boolean isSoldier(Villager v) { return v.getPersistentData().getBoolean("sv_soldier"); }
    private static String prof(Villager v) { return v.getVillagerData().getProfession().name(); }

    private static AABB box(Village v, int r) {
        BlockPos c = v.center;
        return new AABB(c.getX() - r, v.surfaceY - 30, c.getZ() - r, c.getX() + r, v.surfaceY + 60, c.getZ() + r);
    }

    private static BlockPos surface(ServerLevel level, int x, int z) {
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    private static void walk(Villager v, BlockPos p, float speed) {
        v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(p, speed, 1));
        v.getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, speed);
    }

    private static void walkEntity(Villager v, Entity target, float speed) {
        v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(new EntityTracker(target, false), speed, 1));
        v.getNavigation().moveTo(target, speed);
    }

    private void say(ServerLevel level, BlockPos pos, String text) {
        chats.add(new Chat(level.getGameTime(), pos, Component.literal("[Деревня] ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(text).withStyle(ChatFormatting.YELLOW))));
    }

    private void sendNear(ServerLevel level, BlockPos pos, Component msg) {
        for (ServerPlayer p : level.players()) if (p.blockPosition().distSqr(pos) < 100 * 100) p.sendSystemMessage(msg);
    }

    // ---- Общий сундук (склад из 3 сундуков) ----
    private List<Container> chests(ServerLevel level, Village v) {
        List<Container> r = new ArrayList<>();
        if (v.chest == null) return r;
        for (int i = 0; i < 3; i++) {
            BlockPos p = v.chest.offset(i, 0, 0);
            if (!level.hasChunkAt(p)) continue;
            BlockState st = level.getBlockState(p);
            if (!st.is(Blocks.CHEST)) {
                if (!st.canBeReplaced() || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;
                level.setBlock(p, Blocks.CHEST.defaultBlockState(), 3);
            }
            if (level.getBlockEntity(p) instanceof ChestBlockEntity ch) {
                r.add(ch);
            }
        }
        return r;
    }

    private boolean deposit(ServerLevel level, Village v, ItemStack s) {
        for (Container c : chests(level, v)) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack cur = c.getItem(i);
                if (!cur.isEmpty() && ItemStack.isSameItemSameComponents(cur, s) && cur.getCount() + s.getCount() <= cur.getMaxStackSize()) {
                    cur.grow(s.getCount()); c.setChanged(); return true;
                }
            }
            for (int i = 0; i < c.getContainerSize(); i++) {
                if (c.getItem(i).isEmpty()) { c.setItem(i, s.copy()); c.setChanged(); return true; }
            }
        }
        return false;
    }

    private boolean takeFood(ServerLevel level, Village v, int n) {
        List<Container> cs = chests(level, v);
        int total = 0;
        for (Container c : cs) for (int i = 0; i < c.getContainerSize(); i++) if (goodFood(c.getItem(i))) total += c.getItem(i).getCount();
        if (total < n) return false;
        for (Container c : cs) {
            for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
                ItemStack st = c.getItem(i);
                if (!goodFood(st)) continue;
                int take = Math.min(n, st.getCount());
                st.shrink(take);
                n -= take;
            }
            c.setChanged();
        }
        return true;
    }
}
