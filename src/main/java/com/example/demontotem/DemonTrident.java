package com.example.demontotem;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.AttributeModifierSlot;
import net.minecraft.component.type.AttributeModifiersComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.entity.projectile.thrown.SnowballEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.EntityVelocityUpdateS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Трезубец Демона. */
public final class DemonTrident {
    private DemonTrident() {}

    private static final String MOD_ID = "demontotem";
    private static final EntityAttributeModifier.Operation ADD = EntityAttributeModifier.Operation.ADD_VALUE;
    private static final EntityAttributeModifier.Operation MUL = EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;

    public static Item TRIDENT;

    private static final Identifier HELL = Identifier.of(MOD_ID, "hell");
    private static final Identifier TRISHULA = Identifier.of(MOD_ID, "trishula");
    private static final Identifier SHARPNESS = Identifier.of("minecraft", "sharpness");

    // ====== НАСТРОЙКИ ======
    private static final double DAMAGE = 10.0;                // урон в ближнем бою (с Остротой растёт как у мечей)
    private static final double ATTACK_SPEED_MOD = -2.9;      // как у обычного трезубца
    private static final int HELLFIRE_COOLDOWN_TICKS = 28;    // перезарядка эффекта 1,4 сек
    private static final float THROW_SPEED = 2.5F;
    private static final double RANGE = 12.0;                 // дальность броска
    private static final double RANGE_HELL3 = 15.0;           // с Адом III и выше
    private static final int THROW_COOLDOWN = 200;            // 10 сек
    private static final int THROW_COOLDOWN_TRISHULA = 170;   // 8,5 сек
    private static final int DOUBLE_THROW_WINDOW = 60;        // 3 сек на второй бросок (Тришула)
    private static final int ARRIVAL_TICKS = 40;              // сколько игрок летит к трезубцу (2 сек)
    private static final double LAUNCH_UP = 0.545;            // ~2 блока вверх
    private static final double LAUNCH_BACK = 0.459;          // ~4 блока назад
    private static final int GRAB_WINDOW = 60;                // 2 простых удара за 3 сек -> захват
    private static final int GRAB_HOLD_TICKS = 20;            // захват держится 1 сек, потом бросок
    private static final double GRAB_THROW_HORIZONTAL = 1.258;// ~10 блоков
    private static final double GRAB_THROW_VERTICAL = 0.45;
    private static final float GRAB_NO_THROW_PITCH = 25.0F;   // если смотришь вниз сильнее, игрок просто отпускается
    private static final int WALL_WATCH_TICKS = 30;
    private static final int GRAB_COOLDOWN_TICKS = 200;       // захват можно раз в 10 сек
    // =======================

    private static final Identifier TRIDENT_SLOW = Identifier.of(MOD_ID, "trident_slow");
    private static final Identifier TRIDENT_SELF_SPEED = Identifier.of(MOD_ID, "trident_self_speed");
    private static final Identifier THROW_SLOW = Identifier.of(MOD_ID, "trident_throw_slow");
    private static final Identifier THROW_JUMP = Identifier.of(MOD_ID, "trident_throw_jump");
    private static final Identifier WALL_SLOW = Identifier.of(MOD_ID, "trident_wall_slow");
    private static final Identifier TRI_DAMAGE = Identifier.of(MOD_ID, "trishula_damage");
    private static final Identifier TRI_ATTACK_SPEED = Identifier.of(MOD_ID, "trishula_attack_speed");
    private static final Identifier TRI_SPEED = Identifier.of(MOD_ID, "trishula_speed");

    private static boolean inExtraDamage = false;

    private static final Map<UUID, Long> HELLFIRE_CD = new HashMap<>();
    private static final Map<UUID, Long> DOUBLE_WINDOW = new HashMap<>();
    private static final Map<UUID, Long> GRAB_CD = new HashMap<>();

    private static final class Flight {
        final ServerWorld world;
        final SnowballEntity entity;
        final UUID owner;
        final ItemStack stack;
        final Vec3d start;
        final double range;
        final int hell;

        Flight(ServerWorld world, SnowballEntity entity, UUID owner, ItemStack stack, Vec3d start, double range, int hell) {
            this.world = world;
            this.entity = entity;
            this.owner = owner;
            this.stack = stack;
            this.start = start;
            this.range = range;
            this.hell = hell;
        }
    }

    private static final class Arrival {
        final ServerWorld world;
        final UUID owner;
        final Vec3d target;
        final ItemStack stack;
        int ticksLeft;

        Arrival(ServerWorld world, UUID owner, Vec3d target, ItemStack stack, int ticksLeft) {
            this.world = world;
            this.owner = owner;
            this.target = target;
            this.stack = stack;
            this.ticksLeft = ticksLeft;
        }
    }

    private record GrabHit(UUID victim, long first) {}

    private static final class Grab {
        final ServerWorld world;
        final UUID attacker;
        final LivingEntity victim;
        final long end;

        Grab(ServerWorld world, UUID attacker, LivingEntity victim, long end) {
            this.world = world;
            this.attacker = attacker;
            this.victim = victim;
            this.end = end;
        }
    }

    private static final class Watch {
        final LivingEntity victim;
        int ticks;
        int grace;

        Watch(LivingEntity victim, int ticks, int grace) {
            this.victim = victim;
            this.ticks = ticks;
            this.grace = grace;
        }
    }

    private static final List<Flight> FLIGHTS = new ArrayList<>();
    private static final List<Arrival> ARRIVALS = new ArrayList<>();
    private static final Map<UUID, GrabHit> GRAB_HITS = new HashMap<>();
    private static final List<Grab> GRABS = new ArrayList<>();
    private static final List<Watch> WATCHES = new ArrayList<>();

    public static void init() {
        Identifier id = Identifier.of(MOD_ID, "demon_trident");
        RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, id);

        List<Text> lore = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            lore.add(Text.translatable("tooltip." + MOD_ID + ".demon_trident." + i)
                    .formatted(Formatting.GRAY)
                    .styled(style -> style.withItalic(false)));
        }

        Item.Settings settings = new Item.Settings()
                .registryKey(key)
                .maxCount(1)
                .rarity(Rarity.EPIC)
                .enchantable(15)
                .component(DataComponentTypes.ATTRIBUTE_MODIFIERS, AttributeModifiersComponent.builder()
                        .add(EntityAttributes.ATTACK_DAMAGE,
                                new EntityAttributeModifier(Identifier.of("minecraft", "base_attack_damage"),
                                        DAMAGE - 1.0, ADD),
                                AttributeModifierSlot.MAINHAND)
                        .add(EntityAttributes.ATTACK_SPEED,
                                new EntityAttributeModifier(Identifier.of("minecraft", "base_attack_speed"),
                                        ATTACK_SPEED_MOD, ADD),
                                AttributeModifierSlot.MAINHAND)
                        .build())
                .component(DataComponentTypes.LORE, new LoreComponent(lore));

        TRIDENT = Registry.register(Registries.ITEM, key, new DemonTridentItem(settings));

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.COMBAT).register(entries -> entries.add(TRIDENT));

        ServerTickEvents.END_SERVER_TICK.register(DemonTrident::tick);

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamageTaken, damageTaken, blocked) ->
                onMelee(entity, source, baseDamageTaken, blocked));

        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
            HELLFIRE_CD.clear();
            DOUBLE_WINDOW.clear();
            GRAB_CD.clear();
            FLIGHTS.clear();
            ARRIVALS.clear();
            GRAB_HITS.clear();
            GRABS.clear();
            WATCHES.clear();
        });
    }

    // ============ вспомогательное ============

    private static int level(ItemStack stack, Identifier id) {
        return WeaponEnchants.level(stack, id);
    }

    private static float sharpnessBonus(ItemStack stack) {
        int l = level(stack, SHARPNESS);
        return l > 0 ? 1.0F + 0.5F * (l - 1) : 0.0F;
    }

    /**
     * Адский Огонь при критическом ударе, длительность в тиках:
     * без Ада 2 сек, Ад I 2,5 сек, Ад II и III 2 сек, Ад IV и V 3 сек.
     */
    private static int hellfireTicks(int hell) {
        if (hell >= 4) return 60;
        if (hell == 1) return 50;
        return 40;
    }

    /** Критический удар: уровень 1 = 2 сердца в сек (без Ада, Ад I и IV), уровень 2 = 2,5 сердца в сек (Ад II, III и V). */
    private static int hellfireAmp(int hell) {
        return (hell == 2 || hell == 3 || hell >= 5) ? 2 : 1;
    }

    /** Попадание броском: без Ада и Ад I-III 1,5 сердца в сек (уровень 0), Ад IV 2 сердца, Ад V 2,5 сердца. */
    private static int thrownFireAmp(int hell) {
        if (hell >= 5) return 2;
        if (hell == 4) return 1;
        return 0;
    }

    private static void hold(ServerPlayerEntity player, RegistryEntry<EntityAttribute> attribute, Identifier id,
                             double value, EntityAttributeModifier.Operation op, boolean wanted) {
        EntityAttributeInstance inst = player.getAttributeInstance(attribute);
        if (inst == null) return;
        boolean present = inst.hasModifier(id);
        if (wanted && !present) {
            inst.addTemporaryModifier(new EntityAttributeModifier(id, value, op));
        } else if (!wanted && present) {
            inst.removeModifier(id);
        }
    }

    private static void cooldownAll(ServerPlayerEntity player, int ticks) {
        var cooldowns = player.getItemCooldownManager();
        PlayerInventory inventory = player.getInventory();
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.getStack(i);
            if (!stack.isEmpty()) {
                cooldowns.set(stack, ticks);
            }
        }
    }

    private static void launch(LivingEntity target, Vec3d from) {
        double dx = target.getX() - from.x;
        double dz = target.getZ() - from.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-4) {
            dx = 0.0;
            dz = 1.0;
            len = 1.0;
        }
        dx /= len;
        dz /= len;
        target.setVelocity(dx * LAUNCH_BACK, LAUNCH_UP, dz * LAUNCH_BACK);
        if (target instanceof ServerPlayerEntity player) {
            player.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(player));
        }
    }

    // ============ ближний бой ============

    private static void onMelee(LivingEntity target, DamageSource source, float baseDamage, boolean blocked) {
        if (blocked || inExtraDamage) return;
        if (!source.isOf(DamageTypes.PLAYER_ATTACK)) return;
        if (!(source.getAttacker() instanceof ServerPlayerEntity attacker) || attacker == target) return;
        ItemStack weapon = attacker.getMainHandStack();
        if (!weapon.isOf(TRIDENT)) return;

        long now = TimedModifiers.now();
        int hell = level(weapon, HELL);
        int trishula = level(weapon, TRISHULA);
        boolean crit = WeaponEnchants.isCrit(attacker);

        double percent = 0.0;
        double flat = 0.0;

        // Ад I-II: замедление при каждом ударе; Ад III+: +10% к урону удара
        if (hell >= 1) {
            double slow = hell >= 2 ? -0.17 : -0.15;
            TimedModifiers.add(target, EntityAttributes.MOVEMENT_SPEED, TRIDENT_SLOW, slow, MUL, 60);
        }
        if (hell >= 3) percent += 0.10;

        if (crit) {
            // Адский Огонь при критическом ударе, не чаще раза в 1,4 сек
            Long cd = HELLFIRE_CD.get(attacker.getUuid());
            if (cd == null || cd <= now) {
                HELLFIRE_CD.put(attacker.getUuid(), now + HELLFIRE_COOLDOWN_TICKS);
                target.addStatusEffect(new StatusEffectInstance(ModEffects.HELLFIRE,
                        hellfireTicks(hell), hellfireAmp(hell)));
            }
            if (hell >= 5) {
                flat += 8.0; // +4 сердца
                TimedModifiers.add(attacker, EntityAttributes.MOVEMENT_SPEED, TRIDENT_SELF_SPEED, 0.25, MUL, 100);
            } else if (hell == 4) {
                flat += 6.0; // +3 сердца
                TimedModifiers.add(attacker, EntityAttributes.MOVEMENT_SPEED, TRIDENT_SELF_SPEED, 0.15, MUL, 40);
            }
        } else if (trishula > 0) {
            trackGrab(attacker, target, now);
        }

        float extra = (float) (baseDamage * percent + flat);
        if (extra > 0.0F) {
            ServerWorld world = WeaponEnchants.worldOf(target);
            if (world != null) {
                inExtraDamage = true;
                try {
                    target.damage(world, source, baseDamage + extra);
                } finally {
                    inExtraDamage = false;
                }
            }
        }
    }

    // ============ захват (Тришула) ============

    private static void trackGrab(ServerPlayerEntity attacker, LivingEntity target, long now) {
        // оба удара должны быть нанесены в приседе
        if (!attacker.isSneaking()) {
            GRAB_HITS.remove(attacker.getUuid());
            return;
        }
        // захват работает раз в 10 сек
        Long cooldown = GRAB_CD.get(attacker.getUuid());
        if (cooldown != null && cooldown > now) {
            return;
        }
        GrabHit prev = GRAB_HITS.get(attacker.getUuid());
        if (prev != null && prev.victim().equals(target.getUuid()) && now - prev.first() <= GRAB_WINDOW) {
            GRAB_HITS.remove(attacker.getUuid());
            GRAB_CD.put(attacker.getUuid(), now + PitbikerTotem.scaleCooldown(attacker, GRAB_COOLDOWN_TICKS));
            ServerWorld world = WeaponEnchants.worldOf(target);
            if (world != null) {
                GRABS.add(new Grab(world, attacker.getUuid(), target, now + GRAB_HOLD_TICKS));
                if (target instanceof ServerPlayerEntity victim) {
                    cooldownAll(victim, GRAB_HOLD_TICKS + 2); // в захвате нельзя ни есть, ни пользоваться предметами
                }
            }
        } else {
            GRAB_HITS.put(attacker.getUuid(), new GrabHit(target.getUuid(), now));
        }
    }

    private static void tickGrabs(MinecraftServer server, long now) {
        Iterator<Grab> it = GRABS.iterator();
        while (it.hasNext()) {
            Grab g = it.next();
            ServerPlayerEntity attacker = server.getPlayerManager().getPlayer(g.attacker);
            if (attacker == null || g.victim.isRemoved() || !g.victim.isAlive()) {
                it.remove();
                continue;
            }
            double yaw = Math.toRadians(attacker.getYaw());
            double lx = -Math.sin(yaw);
            double lz = Math.cos(yaw);
            if (now >= g.end) {
                it.remove();
                if (attacker.getPitch() > GRAB_NO_THROW_PITCH) {
                    continue; // смотрит вниз: игрока просто отпускаем
                }
                g.victim.setVelocity(lx * GRAB_THROW_HORIZONTAL, GRAB_THROW_VERTICAL, lz * GRAB_THROW_HORIZONTAL);
                if (g.victim instanceof ServerPlayerEntity p) {
                    p.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(p));
                }
                WATCHES.add(new Watch(g.victim, WALL_WATCH_TICKS, 3));
                continue;
            }
            // держим цель перед владельцем
            g.victim.requestTeleport(attacker.getX() + lx * 1.6, attacker.getY() + 0.2, attacker.getZ() + lz * 1.6);
            g.victim.setVelocity(Vec3d.ZERO);
            g.victim.addStatusEffect(new StatusEffectInstance(ModEffects.CONFINEMENT, 5, 0));
        }
    }

    private static void tickWatches() {
        Iterator<Watch> it = WATCHES.iterator();
        while (it.hasNext()) {
            Watch w = it.next();
            w.ticks--;
            w.grace--;
            if (w.victim.isRemoved() || !w.victim.isAlive() || w.ticks <= 0) {
                it.remove();
            } else if (w.grace <= 0) {
                if (w.victim.horizontalCollision) {
                    // врезался в стену: -30% к скорости и Слабость II на 5 сек
                    TimedModifiers.add(w.victim, EntityAttributes.MOVEMENT_SPEED, WALL_SLOW, -0.30, MUL, 100);
                    w.victim.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, 100, 1));
                    it.remove();
                } else if (w.victim.isOnGround()) {
                    it.remove(); // приземлился на пол: без последствий
                }
            }
        }
    }

    // ============ бросок ============

    static void throwTrident(ServerWorld world, ServerPlayerEntity player, ItemStack stack) {
        long now = TimedModifiers.now();
        int hell = level(stack, HELL);
        int trishula = level(stack, TRISHULA);

        // перезарядка броска; с Тришулой можно бросить дважды за 3 секунды
        if (trishula > 0) {
            Long until = DOUBLE_WINDOW.get(player.getUuid());
            if (until != null && until >= now) {
                DOUBLE_WINDOW.remove(player.getUuid());
                player.getItemCooldownManager().set(new ItemStack(TRIDENT),
                        PitbikerTotem.scaleCooldown(player, THROW_COOLDOWN_TRISHULA));
            } else {
                DOUBLE_WINDOW.put(player.getUuid(), now + DOUBLE_THROW_WINDOW);
            }
        } else {
            player.getItemCooldownManager().set(new ItemStack(TRIDENT),
                    PitbikerTotem.scaleCooldown(player, THROW_COOLDOWN));
        }

        ItemStack thrown = stack.copyWithCount(1);
        stack.decrement(1);

        world.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENTITY_SPLASH_POTION_THROW, SoundCategory.PLAYERS, 0.8F, 0.6F);

        SnowballEntity projectile = new SnowballEntity(world, player, thrown.copyWithCount(1));
        projectile.setVelocity(player, player.getPitch(), player.getYaw(), 0.0F, THROW_SPEED, 0.0F);
        world.spawnEntity(projectile);

        Vec3d start = new Vec3d(player.getX(), player.getEyeY(), player.getZ());
        double range = hell >= 3 ? RANGE_HELL3 : RANGE;
        FLIGHTS.add(new Flight(world, projectile, player.getUuid(), thrown, start, range, hell));
    }

    private static void tickFlights(MinecraftServer server) {
        Iterator<Flight> it = FLIGHTS.iterator();
        while (it.hasNext()) {
            Flight f = it.next();
            Vec3d pos = new Vec3d(f.entity.getX(), f.entity.getY(), f.entity.getZ());
            boolean done = f.entity.isRemoved();
            if (!done && pos.distanceTo(f.start) >= f.range) {
                f.entity.discard();
                done = true;
            }
            if (!done) continue;
            it.remove();

            ServerPlayerEntity owner = server.getPlayerManager().getPlayer(f.owner);
            LivingEntity victim = findVictim(f.world, pos, f.owner);
            if (owner != null && victim != null) {
                hitVictim(f.world, owner, victim, pos, f.stack, f.hell);
            }
            int arrival = ARRIVAL_TICKS;
            if (f.hell >= 5) arrival -= 30;      // быстрее на 1,5 сек
            else if (f.hell == 4) arrival -= 20; // быстрее на 1 сек
            ARRIVALS.add(new Arrival(f.world, f.owner, pos, f.stack, Math.max(arrival, 5)));
        }
    }

    private static LivingEntity findVictim(ServerWorld world, Vec3d pos, UUID owner) {
        Box box = new Box(pos.x - 2, pos.y - 2, pos.z - 2, pos.x + 2, pos.y + 2, pos.z + 2);
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, box,
                le -> le.isAlive() && !le.getUuid().equals(owner))) {
            double d = e.squaredDistanceTo(pos.x, pos.y, pos.z);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }

    private static void hitVictim(ServerWorld world, ServerPlayerEntity owner, LivingEntity victim,
                                  Vec3d pos, ItemStack stack, int hell) {
        float damage = (float) DAMAGE + sharpnessBonus(stack);
        if (hell >= 3) damage *= 1.07F; // бросок сильнее на 7%
        victim.damage(world, world.getDamageSources().playerAttack(owner), damage);

        if (victim.isAlive()) {
            int weaknessTicks = 100;
            int weaknessAmp = 0;
            int thrownFireTicks = 40;
            int debuffTicks = 0;
            if (hell >= 5) {
                weaknessTicks = 100;
                weaknessAmp = 1;
                thrownFireTicks = 100;
                debuffTicks = 100;
            } else if (hell == 4) {
                weaknessTicks = 80;
                weaknessAmp = 1;
                thrownFireTicks = 80;
                debuffTicks = 80;
            }
            victim.addStatusEffect(new StatusEffectInstance(StatusEffects.WEAKNESS, weaknessTicks, weaknessAmp));
            victim.addStatusEffect(new StatusEffectInstance(ModEffects.HELLFIRE, thrownFireTicks, thrownFireAmp(hell)));
            if (debuffTicks > 0) {
                TimedModifiers.add(victim, EntityAttributes.MOVEMENT_SPEED, THROW_SLOW, -0.20, MUL, debuffTicks);
                TimedModifiers.add(victim, EntityAttributes.JUMP_STRENGTH, THROW_JUMP, -0.20, MUL, debuffTicks);
            }
            launch(victim, new Vec3d(owner.getX(), owner.getY(), owner.getZ()));
        }

        if (hell >= 5) {
            explode(world, owner, pos);
        }
    }

    /** Взрыв Ада V: 3 сердца урона и Адский Огонь на 5 сек в радиусе 4 блоков, блоки не ломаются. */
    private static void explode(ServerWorld world, ServerPlayerEntity owner, Vec3d pos) {
        world.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENTITY_SPLASH_POTION_BREAK, SoundCategory.PLAYERS, 1.5F, 0.5F);
        world.spawnParticles(ParticleTypes.EXPLOSION, pos.x, pos.y + 0.5, pos.z, 6, 1.0, 0.5, 1.0, 0.0);
        world.spawnParticles(ParticleTypes.FLAME, pos.x, pos.y + 0.5, pos.z, 80, 1.5, 0.8, 1.5, 0.08);

        Box box = new Box(pos.x - 4, pos.y - 4, pos.z - 4, pos.x + 4, pos.y + 4, pos.z + 4);
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, box,
                le -> le.isAlive() && !le.getUuid().equals(owner.getUuid()))) {
            if (e.squaredDistanceTo(pos.x, pos.y, pos.z) > 16.0) continue;
            e.damage(world, world.getDamageSources().playerAttack(owner), 6.0F); // 3 сердца
            if (e.isAlive()) {
                e.addStatusEffect(new StatusEffectInstance(ModEffects.HELLFIRE, 100, 2));
            }
        }
    }

    private static void tickArrivals(MinecraftServer server) {
        Iterator<Arrival> it = ARRIVALS.iterator();
        while (it.hasNext()) {
            Arrival a = it.next();
            ServerPlayerEntity owner = server.getPlayerManager().getPlayer(a.owner);
            if (owner == null || !owner.isAlive()) {
                // владельца нет: трезубец падает на месте
                a.world.spawnEntity(new ItemEntity(a.world, a.target.x, a.target.y, a.target.z, a.stack));
                it.remove();
                continue;
            }
            a.ticksLeft--;
            if (a.ticksLeft <= 0) {
                owner.requestTeleport(a.target.x, a.target.y, a.target.z);
                owner.setVelocity(Vec3d.ZERO);
                owner.fallDistance = 0;
                owner.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(owner));
                if (owner.getMainHandStack().isEmpty()) {
                    owner.setStackInHand(Hand.MAIN_HAND, a.stack);
                } else {
                    owner.getInventory().offerOrDrop(a.stack);
                }
                it.remove();
                continue;
            }
            // летим к трезубцу
            Vec3d current = new Vec3d(owner.getX(), owner.getY(), owner.getZ());
            Vec3d velocity = a.target.subtract(current).multiply(1.0 / a.ticksLeft);
            owner.setVelocity(velocity);
            owner.fallDistance = 0;
            owner.networkHandler.sendPacket(new EntityVelocityUpdateS2CPacket(owner));
        }
    }

    // ============ тик ============

    private static void tick(MinecraftServer server) {
        long now = TimedModifiers.now();

        // Тришула в основной руке: урон 9, +10% к скорости атаки и к скорости
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            ItemStack main = player.getMainHandStack();
            boolean tri = main.isOf(TRIDENT) && level(main, TRISHULA) > 0;
            hold(player, EntityAttributes.ATTACK_DAMAGE, TRI_DAMAGE, -1.0, ADD, tri);
            hold(player, EntityAttributes.ATTACK_SPEED, TRI_ATTACK_SPEED, 0.10, MUL, tri);
            hold(player, EntityAttributes.MOVEMENT_SPEED, TRI_SPEED, 0.10, MUL, tri);
        }

        // окно второго броска закончилось: включаем перезарядку
        Iterator<Map.Entry<UUID, Long>> window = DOUBLE_WINDOW.entrySet().iterator();
        while (window.hasNext()) {
            Map.Entry<UUID, Long> entry = window.next();
            if (entry.getValue() < now) {
                window.remove();
                ServerPlayerEntity p = server.getPlayerManager().getPlayer(entry.getKey());
                if (p != null) {
                    p.getItemCooldownManager().set(new ItemStack(TRIDENT),
                            PitbikerTotem.scaleCooldown(p, THROW_COOLDOWN_TRISHULA));
                }
            }
        }
        HELLFIRE_CD.values().removeIf(until -> until < now);
        GRAB_CD.values().removeIf(until -> until < now);
        GRAB_HITS.values().removeIf(g -> now - g.first() > GRAB_WINDOW);

        tickFlights(server);
        tickArrivals(server);
        tickGrabs(server, now);
        tickWatches();
    }
}
