package com.example.demontotem;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Тотем Питбайкера. */
public final class PitbikerTotem {
    private PitbikerTotem() {}

    private static final String MOD_ID = "demontotem";
    private static final EntityAttributeModifier.Operation MUL = EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;

    public static Item TOTEM;

    // ====== НАСТРОЙКИ ======
    // пока тотем в руке (в процентах)
    private static final double HOLD_DAMAGE = 0.10;          // +10% к урону
    private static final double HOLD_JUMP = 0.10;            // +10% к прыжку
    private static final double HOLD_SPEED = 0.10;           // +10% к скорости
    private static final double HOLD_ATTACK_SPEED = -0.08;   // -8% к скорости атаки
    private static final double WEAPON_COOLDOWN_FACTOR = 1.10; // перезарядка наших оружий +10%
    // способность на Z
    private static final int ABILITY_TICKS = 60;             // 3 сек
    private static final int COOLDOWN_TICKS = 300;           // 15 сек
    private static final double BUFF_DAMAGE = 0.20;          // +20% к урону
    private static final double BUFF_ATTACK_SPEED = -0.04;   // -4% к скорости атаки
    private static final double BUFF_SPEED = 0.30;           // +30% к скорости
    private static final double BUFF_JUMP = 0.30;            // +30% к прыжку
    private static final int CHUSHPAN_TICKS = 100;           // Чушпан на 5 сек
    // =======================

    private static final Identifier HOLD_DAMAGE_ID = Identifier.of(MOD_ID, "pit_totem_damage");
    private static final Identifier HOLD_JUMP_ID = Identifier.of(MOD_ID, "pit_totem_jump");
    private static final Identifier HOLD_SPEED_ID = Identifier.of(MOD_ID, "pit_totem_speed");
    private static final Identifier HOLD_ATTACK_SPEED_ID = Identifier.of(MOD_ID, "pit_totem_attack_speed");
    private static final Identifier BUFF_DAMAGE_ID = Identifier.of(MOD_ID, "pit_totem_buff_damage");
    private static final Identifier BUFF_ATTACK_SPEED_ID = Identifier.of(MOD_ID, "pit_totem_buff_attack_speed");
    private static final Identifier BUFF_SPEED_ID = Identifier.of(MOD_ID, "pit_totem_buff_speed");
    private static final Identifier BUFF_JUMP_ID = Identifier.of(MOD_ID, "pit_totem_buff_jump");

    /** Игрок -> до какого тика активна способность. */
    private static final Map<UUID, Long> ACTIVE = new HashMap<>();

    public static void init() {
        Identifier id = Identifier.of(MOD_ID, "pitbiker_totem");
        RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, id);

        List<Text> lore = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            lore.add(Text.translatable("tooltip." + MOD_ID + ".pitbiker_totem." + i)
                    .formatted(Formatting.GRAY)
                    .styled(style -> style.withItalic(false)));
        }
        TOTEM = Registry.register(Registries.ITEM, key, new Item(new Item.Settings()
                .registryKey(key)
                .maxCount(1)
                .rarity(Rarity.EPIC)
                .component(DataComponentTypes.LORE, new LoreComponent(lore))));

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(TOTEM));

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            long now = TimedModifiers.now();
            ACTIVE.values().removeIf(until -> until < now);
            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                boolean has = held(player) != null;
                hold(player, EntityAttributes.ATTACK_DAMAGE, HOLD_DAMAGE_ID, HOLD_DAMAGE, has);
                hold(player, EntityAttributes.JUMP_STRENGTH, HOLD_JUMP_ID, HOLD_JUMP, has);
                hold(player, EntityAttributes.MOVEMENT_SPEED, HOLD_SPEED_ID, HOLD_SPEED, has);
                hold(player, EntityAttributes.ATTACK_SPEED, HOLD_ATTACK_SPEED_ID, HOLD_ATTACK_SPEED, has);
            }
        });

        // во время способности каждый удар вешает Чушпан
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamageTaken, damageTaken, blocked) -> {
            if (blocked) return;
            if (!(source.getAttacker() instanceof ServerPlayerEntity attacker) || attacker == entity) return;
            if (!(source.isOf(DamageTypes.PLAYER_ATTACK) || source.isOf(DamageTypes.MACE_SMASH))) return;
            Long until = ACTIVE.get(attacker.getUuid());
            if (until == null || until < TimedModifiers.now()) return;
            entity.addStatusEffect(new StatusEffectInstance(ModEffects.CHUSHPAN, CHUSHPAN_TICKS, 0));
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> ACTIVE.clear());
    }

    /** Нажатие Z. true, если в руке Тотем Питбайкера (клавиша обработана). */
    public static boolean activate(ServerPlayerEntity player) {
        ItemStack totem = held(player);
        if (totem == null) return false;
        if (player.getItemCooldownManager().isCoolingDown(totem)) return true;

        TimedModifiers.add(player, EntityAttributes.ATTACK_DAMAGE, BUFF_DAMAGE_ID, BUFF_DAMAGE, MUL, ABILITY_TICKS);
        TimedModifiers.add(player, EntityAttributes.ATTACK_SPEED, BUFF_ATTACK_SPEED_ID, BUFF_ATTACK_SPEED, MUL, ABILITY_TICKS);
        TimedModifiers.add(player, EntityAttributes.MOVEMENT_SPEED, BUFF_SPEED_ID, BUFF_SPEED, MUL, ABILITY_TICKS);
        TimedModifiers.add(player, EntityAttributes.JUMP_STRENGTH, BUFF_JUMP_ID, BUFF_JUMP, MUL, ABILITY_TICKS);
        ACTIVE.put(player.getUuid(), TimedModifiers.now() + ABILITY_TICKS);
        player.getItemCooldownManager().set(totem, COOLDOWN_TICKS);
        return true;
    }

    /** Перезарядка оружий нашего мода: +10%, пока Тотем Питбайкера в руке. */
    static int scaleCooldown(ServerPlayerEntity player, int ticks) {
        return held(player) != null ? (int) Math.round(ticks * WEAPON_COOLDOWN_FACTOR) : ticks;
    }

    static ItemStack held(ServerPlayerEntity player) {
        if (player.getMainHandStack().isOf(TOTEM)) return player.getMainHandStack();
        if (player.getOffHandStack().isOf(TOTEM)) return player.getOffHandStack();
        return null;
    }

    private static void hold(ServerPlayerEntity player, RegistryEntry<EntityAttribute> attribute, Identifier id,
                             double value, boolean wanted) {
        EntityAttributeInstance inst = player.getAttributeInstance(attribute);
        if (inst == null) return;
        boolean present = inst.hasModifier(id);
        if (wanted && !present) {
            inst.addTemporaryModifier(new EntityAttributeModifier(id, value, MUL));
        } else if (!wanted && present) {
            inst.removeModifier(id);
        }
    }
}
