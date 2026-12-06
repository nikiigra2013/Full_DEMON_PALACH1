package com.example.demontotem;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

/** Новые эффекты: Ступор и Кровоточение. */
public final class ModEffects {
    private ModEffects() {}

    public static RegistryEntry<StatusEffect> STUPOR;
    public static RegistryEntry<StatusEffect> BLEEDING;
    public static RegistryEntry<StatusEffect> CONFINEMENT;
    public static RegistryEntry<StatusEffect> HELLFIRE;
    public static RegistryEntry<StatusEffect> CHUSHPAN;

    public static void init() {
        STUPOR = Registry.registerReference(Registries.STATUS_EFFECT,
                Identifier.of("demontotem", "stupor"), new StuporEffect());
        BLEEDING = Registry.registerReference(Registries.STATUS_EFFECT,
                Identifier.of("demontotem", "bleeding"), new BleedingEffect());
        CONFINEMENT = Registry.registerReference(Registries.STATUS_EFFECT,
                Identifier.of("demontotem", "confinement"), new ConfinementEffect());
        HELLFIRE = Registry.registerReference(Registries.STATUS_EFFECT,
                Identifier.of("demontotem", "hellfire"), new HellfireEffect());
        CHUSHPAN = Registry.registerReference(Registries.STATUS_EFFECT,
                Identifier.of("demontotem", "chushpan"), new ChushpanEffect());
    }

    /** Ступор: обездвиженность, -10% к урону и -10% к скорости атаки. */
    private static class StuporEffect extends StatusEffect {
        StuporEffect() {
            super(StatusEffectCategory.HARMFUL, 0x6A4A8A);
            addAttributeModifier(EntityAttributes.MOVEMENT_SPEED, Identifier.of("demontotem", "stupor_speed"),
                    -1.0, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            addAttributeModifier(EntityAttributes.JUMP_STRENGTH, Identifier.of("demontotem", "stupor_jump"),
                    -1.0, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            addAttributeModifier(EntityAttributes.ATTACK_DAMAGE, Identifier.of("demontotem", "stupor_damage"),
                    -0.10, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            addAttributeModifier(EntityAttributes.ATTACK_SPEED, Identifier.of("demontotem", "stupor_attack_speed"),
                    -0.10, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
    }

    /**
     * Адский Огонь: каждые 0,5 сек наносит обычный урон, который уменьшают броня и зачарование Защита.
     * Огнеупорность на него не действует. Уровень 0 = 1,5 сердца в сек, 1 = 2 сердца, 2 = 2,5 сердца
     * (до учёта брони).
     */
    private static class HellfireEffect extends StatusEffect {
        HellfireEffect() {
            super(StatusEffectCategory.HARMFUL, 0xE0601A);
        }

        @Override
        public boolean canApplyUpdateEffect(int duration, int amplifier) {
            return duration % 10 == 0; // 2 раза в секунду
        }

        @Override
        public boolean applyUpdateEffect(ServerWorld world, LivingEntity entity, int amplifier) {
            world.spawnParticles(ParticleTypes.FLAME, entity.getX(), entity.getY() + entity.getHeight() / 2.0,
                    entity.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
            if (entity instanceof ServerPlayerEntity player && (player.isCreative() || player.isSpectator())) {
                return true;
            }
            // за полсекунды: 1,5 + 0,5 * уровень HP (то есть 3 / 4 / 5 HP в секунду)
            float damage = 1.5F + 0.5F * amplifier;
            // обычный урон (не огненный): броню и Защиту учитывает, а Огнеупорность нет.
            // Неуязвимость после удара на время пропускаем, чтобы урон проходил каждый раз.
            int previousInvulnerability = entity.timeUntilRegen;
            entity.timeUntilRegen = 0;
            entity.damage(world, world.getDamageSources().generic(), damage);
            entity.timeUntilRegen = previousInvulnerability;
            return true;
        }
    }

    /** Чушпан: -10% к скорости, -4% к скорости атаки, -5% к прыжку. */
    private static class ChushpanEffect extends StatusEffect {
        ChushpanEffect() {
            super(StatusEffectCategory.HARMFUL, 0x8A7A5A);
            addAttributeModifier(EntityAttributes.MOVEMENT_SPEED, Identifier.of("demontotem", "chushpan_speed"),
                    -0.10, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            addAttributeModifier(EntityAttributes.ATTACK_SPEED, Identifier.of("demontotem", "chushpan_attack_speed"),
                    -0.04, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            addAttributeModifier(EntityAttributes.JUMP_STRENGTH, Identifier.of("demontotem", "chushpan_jump"),
                    -0.05, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
    }

    /** Заточение: -30% к скорости; пока эффект есть, нельзя бить, ломать, ставить блоки и пользоваться предметами. */
    private static class ConfinementEffect extends StatusEffect {
        ConfinementEffect() {
            super(StatusEffectCategory.HARMFUL, 0x3E2A70);
            addAttributeModifier(EntityAttributes.MOVEMENT_SPEED, Identifier.of("demontotem", "confinement_speed"),
                    -0.30, EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }
    }

    /** Кровоточение: раз в 0,75 сек отнимает 1 + 0,5*уровень HP напрямую; при 60 тиках уровень 0 = 2 сердца, уровень 1 = 3 сердца. */
    private static class BleedingEffect extends StatusEffect {
        BleedingEffect() {
            super(StatusEffectCategory.HARMFUL, 0x9A1020);
        }

        @Override
        public boolean canApplyUpdateEffect(int duration, int amplifier) {
            return duration % 15 == 0;
        }

        @Override
        public boolean applyUpdateEffect(ServerWorld world, LivingEntity entity, int amplifier) {
            if (entity instanceof ServerPlayerEntity player && (player.isCreative() || player.isSpectator())) {
                return true;
            }
            float damage = 1.0F + 0.5F * amplifier; // уровень 0: 2 сердца за 3 сек, уровень 1: 3 сердца за 3 сек
            if (entity.getHealth() > damage) {
                // «чистый» урон: не зависит ни от брони, ни от зачарований, ни от эффектов
                entity.setHealth(entity.getHealth() - damage);
                world.sendEntityStatus(entity, (byte) 2); // анимация и звук получения урона
            } else {
                // смертельный удар проводим обычным уроном, чтобы сработала смерть/тотем
                entity.damage(world, world.getDamageSources().magic(), damage);
            }
            return true;
        }
    }
}
