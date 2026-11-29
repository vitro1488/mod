package com.smartvillages;
import net.minecraft.util.RandomSource;

import com.smartvillages.VillageData.Village;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
        if (level.getGameTime() % 10 == 1) ironDoors(level);
        if (level.dimension() != Level.OVERWORLD) return;
        long t = level.getGameTime();
        VillageData data = VillageData.get(level);
        if (t % 100 == 7) discover(level, data);
        if (t % 20 == 3) {
            for (Village v : data.villages) tickVillage(level, v, t);
            data.setDirty();
        }
        if (t % 10 == 5) for (Village v : data.villages) if (!v.abandoned) soldiers(level, v, t);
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
        }
        int have = level.getEntitiesOfClass(Villager.class, box(v, 40), Entity::isAlive).size();
        VillagerProfession[] starters = {VillagerProfession.MASON, VillagerProfession.FARMER, VillagerProfession.BUTCHER,
                VillagerProfession.TOOLSMITH, VillagerProfession.WEAPONSMITH, VillagerProfession.FLETCHER, VillagerProfession.ARMORER};
        for (int i = have; i < 10; i++) {
            int x = p.getX() + level.random.nextInt(-5, 6), z = p.getZ() + level.random.nextInt(-5, 6);
            Villager nv = spawnVillager(level, surface(level, x, z), false);
            if (nv != null && i - have < starters.length) setProf(nv, starters[i - have]); // остальные — без профессии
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
        buildStep(level, v, adults, pop);
        jobs(level, v, adults, t);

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

    // =================== постройка ===================
    private void buildStep(ServerLevel level, Village v, List<Villager> adults, int pop) {
        if (v.siege) return;
        List<Villager> masons = adults.stream().filter(x -> prof(x).equals("mason")).toList();
        if (masons.isEmpty()) {
            if (level.getGameTime() % 1200 < 20) {
                Villager nv = spawnVillager(level, surface(level, v.center.getX() + 3, v.center.getZ() + 3), false);
                if (nv != null) { setProf(nv, VillagerProfession.MASON); say(level, v.center, "В деревню пришёл каменщик — начнётся стройка."); }
            }
            return;
        }
        int budget = 8 * Math.min(masons.size(), 5);
        BlockPos target = null;

        int wantHouses = Math.min(Blueprints.HOUSE_SLOTS.length, (pop + 1) / 2);
        if (v.houses < wantHouses) {
            int[] sl = Blueprints.HOUSE_SLOTS[v.houses];
            BlockPos h0 = v.center.offset(sl[0], 0, sl[1]);
            if (v.houseY == NONE) {
                if (!level.hasChunkAt(h0.offset(3, 0, 3))) return;
                v.houseY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, h0.getX() + 3, h0.getZ() + 3);
                if (v.houses == 0) say(level, v.center, "Жители начали строить дома — деревня растёт!");
            }
            BlockPos ho = new BlockPos(h0.getX(), v.houseY, h0.getZ());
            String hk = v.center.asLong() + "h" + v.houses;
            Blueprints.Plan plan = plans.computeIfAbsent(hk, k -> Blueprints.house(ho));
            v.houseIdx = run(level, plan, v.houseIdx, budget);
            target = v.houseIdx < plan.pos().length ? plan.pos()[v.houseIdx] : null;
            if (v.houseIdx >= plan.pos().length) {
                plans.remove(hk);
                v.houses++;
                v.houseIdx = 0;
                v.houseY = NONE;
                say(level, v.center, "Построен дом №" + v.houses + ".");
            }
        } else if (!v.fenceDone) {
            target = fenceStep(level, v, budget);
            if (v.fenceIdx >= 8 * Blueprints.R) {
                v.fenceDone = true;
                say(level, v.center, "Забор вокруг деревни готов!");
            }
        } else if (pop >= 15 && !v.officeDone) {
            BlockPos o0 = Blueprints.officeCorner(v.center);
            if (v.officeY == NONE) {
                if (!level.hasChunkAt(o0.offset(10, 0, 10))) return;
                v.officeY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, o0.getX() + 10, o0.getZ() + 10);
                say(level, v.center, "Нас уже 15! Жители начали строить большой офис.");
            }
            BlockPos o = new BlockPos(o0.getX(), v.officeY, o0.getZ());
            Blueprints.Plan plan = plans.computeIfAbsent(v.center.asLong() + "o", k -> Blueprints.office(o));
            v.officeIdx = run(level, plan, v.officeIdx, budget);
            target = v.officeIdx < plan.pos().length ? plan.pos()[v.officeIdx] : null;
            if (v.officeIdx >= plan.pos().length) {
                v.officeDone = true;
                plans.remove(v.center.asLong() + "o");
                say(level, v.center, "Офис построен!");
            }
        } else if (pop >= 30 && !v.bunkerDone) {
            if (v.bunkerY == NONE) {
                BlockPos probe = Blueprints.bunkerOrigin(v.center, 0);
                if (!level.hasChunkAt(probe)) return;
                v.bunkerY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, probe.getX(), probe.getZ());
                say(level, v.center, "Нас 30! Жители начали строить бетонный бункер под землёй.");
            }
            BlockPos o = Blueprints.bunkerOrigin(v.center, v.bunkerY);
            Blueprints.Plan plan = plans.computeIfAbsent(v.center.asLong() + "b", k -> Blueprints.bunker(o));
            v.bunkerIdx = run(level, plan, v.bunkerIdx, budget);
            target = v.bunkerIdx < plan.pos().length ? plan.pos()[v.bunkerIdx] : null;
            if (v.bunkerIdx >= plan.pos().length) {
                v.bunkerDone = true;
                plans.remove(v.center.asLong() + "b");
                if (level.getBlockEntity(Blueprints.bunkerChest(o)) instanceof ChestBlockEntity ch)
                    for (int i = 0; i < 6; i++) ch.setItem(i, new ItemStack(Items.BREAD, 64));
                say(level, v.center, "Бункер готов! Железные двери, серый бетон, запас еды.");
            }
        }
        if (target != null) {
            for (Villager m : masons) if (m.distanceToSqr(target.getX(), target.getY(), target.getZ()) > 36) walk(m, target.above(), 0.6F);
        }
    }

    private int run(ServerLevel level, Blueprints.Plan plan, int idx, int budget) {
        int scans = 0;
        while (budget > 0 && idx < plan.pos().length && scans++ < 700) {
            BlockPos p = plan.pos()[idx];
            if (!level.hasChunkAt(p)) break;
            BlockState tgt = plan.st()[idx];
            if (level.getBlockState(p) != tgt) { level.setBlock(p, tgt, 3); budget--; }
            idx++;
        }
        return idx;
    }

    private BlockPos fenceStep(ServerLevel level, Village v, int budget) {
        int R = Blueprints.R, total = 8 * R, scans = 0;
        BlockPos last = null;
        while (budget > 0 && v.fenceIdx < total && scans++ < 300) {
            int i = v.fenceIdx;
            BlockPos g = Blueprints.ring(v.center, R, i);
            if (!level.hasChunkAt(g)) break;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, g.getX(), g.getZ());
            BlockPos p = new BlockPos(g.getX(), y, g.getZ());
            last = p;
            if (level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) && level.getBlockState(p).canBeReplaced()) {
                boolean gate = (i % (2 * R)) == R;
                int side = i / (2 * R);
                BlockState s = gate
                        ? Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, side % 2 == 0 ? Direction.NORTH : Direction.EAST)
                        : Blocks.OAK_FENCE.defaultBlockState();
                level.setBlock(p, s, 3);
                budget--;
            }
            v.fenceIdx++;
        }
        return last;
    }

    // =================== профессии ===================
    private void jobs(ServerLevel level, Village v, List<Villager> adults, long t) {
        long sec = t / 20;
        List<Animal> animals = animals(level, v);
        for (Villager a : adults) {
            if (isSoldier(a)) continue;
            switch (prof(a)) {
                case "farmer" -> { if (sec % 10 == 0) farm(level, v, animals); }
                case "shepherd" -> { if (sec % 15 == 0) breed(animals, Sheep.class); }
                case "butcher" -> butcher(level, v, a, animals, t);
                case "fisherman" -> { if (sec % 20 == 0) deposit(level, v, new ItemStack(Items.COOKED_COD, 2)); }
                case "cleric" -> { if (sec % 5 == 0) heal(level, a); }
                case "toolsmith" -> { miner(level, v, a, sec); }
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
        if (r.nextInt(4) == 0) return; // часть жителей остаётся без профессии
        Object[][] quota = {{VillagerProfession.MASON, 2}, {VillagerProfession.FARMER, 2}, {VillagerProfession.BUTCHER, 1},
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
        BlockPos outer = Blueprints.outerDoor(o), inner = Blueprints.innerDoor(o);
        BlockPos front = Blueprints.front(o), inside = Blueprints.inside(o);

        boolean openOuter = false, openInner = false;
        for (Villager x : vs) {
            BlockPos p = x.blockPosition();
            boolean ins = Blueprints.inBunker(o, p);
            if (v.evac) {
                if (!healthy(x)) continue;
                if (!ins) {
                    boolean closeToDoor = p.distSqr(front) < 100;
                    walk(x, closeToDoor ? inside : front, 0.95F);
                } else if (p.getX() < o.getX() + 16) walk(x, inside, 0.9F);
                if (p.distSqr(outer) < 144 && noEnemy(enemies, outer, 49)) openOuter = true;
                if (p.distSqr(inner) < 144 && noEnemy(enemies, inner, 49)) openInner = true;
            } else if (ins) {
                walk(x, front, 0.8F);
                openOuter = true; openInner = true;
            }
        }
        setDoor(level, outer, openOuter);
        setDoor(level, inner, openInner);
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
                locked.add(Blueprints.outerDoor(o).asLong());
                locked.add(Blueprints.innerDoor(o).asLong());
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
        if (v.evac) first = pick(level, "Все в бункер!", "Быстрее, к железным дверям!", "Не отставайте!");
        else if (v.siege) first = pick(level, "Монстры у ворот!", "Армия, держим оборону!", "Не дайте им пройти!");
        else if (!v.fenceDone && level.random.nextInt(3) == 0) first = "Каменщики ещё достраивают забор по периметру.";
        else if (pop >= 15 && !v.officeDone && level.random.nextInt(3) == 0) first = "Офис растёт на глазах, скоро заселимся!";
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
            case "mason" -> pick(r, "Камень к камню — и построим город.", "Забор, офис, бункер — всё будет.");
            case "librarian" -> pick(r, "Записал в хронику: деревня растёт.", "Книг у нас скоро будет больше, чем жителей.");
            case "cartographer" -> pick(r, "Нарисовал карту окрестностей.", "За забором ещё много неизведанного.");
            case "toolsmith" -> pick(r, "Спустился в шахту — принёс руду в общий сундук.", "Кирка ещё крепкая, угля и железа хватит всем.", "В глубине видел блеск алмазов!");
            case "weaponsmith", "armorer", "fletcher" -> pick(r, "Оружие для армии — моя работа.", "Стрелы и клинки в порядке.");
            default -> pick(r, "Хороший сегодня день.", "Игрок нам друг — пусть берёт еду из сундуков.", "Когда нас станет больше, построим офис.");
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
                if (ch.getCustomName() == null) ch.setCustomName(Component.literal("Общий сундук"));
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
        for (Container c : cs) for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).has(DataComponents.FOOD)) total += c.getItem(i).getCount();
        if (total < n) return false;
        for (Container c : cs) {
            for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
                ItemStack st = c.getItem(i);
                if (!st.has(DataComponents.FOOD)) continue;
                int take = Math.min(n, st.getCount());
                st.shrink(take);
                n -= take;
            }
            c.setChanged();
        }
        return true;
    }
}
