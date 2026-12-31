package dev.marston.randomloot.loot.modifiers;

import dev.marston.randomloot.loot.LootArmorItem;
import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.stats.ModStat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Routes damage taken by a wearer to their Random Armor pieces: wearer-hurt
 * traits ({@link WearerHurtModifier}), armor XP (armor levels from absorbing
 * hits, like tools level from swinging), and Unbreaking's chance to skip armor
 * durability loss. Reached from both loaders through
 * {@link dev.marston.randomloot.platform.GameHooks}, whose {@code damagePre},
 * {@code damagePost} and {@code armorHurt} say what a loader hands each method.
 */
public final class ArmorDispatcher {

	private ArmorDispatcher() {
	}

	/**
	 * The entity's worn Random Armor pieces. Lazily allocated: this runs for every
	 * damage event on every living entity server-wide, and almost none of them
	 * wear loot armor.
	 */
	private static List<ItemStack> wornLootArmor(LivingEntity entity) {
		List<ItemStack> worn = null;
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
				continue;
			}

			ItemStack stack = entity.getItemBySlot(slot);
			if (stack.getItem() instanceof LootArmorItem) {
				if (worn == null) {
					worn = new ArrayList<>(4);
				}
				worn.add(stack);
			}
		}
		return worn == null ? List.of() : worn;
	}

	/** Pre-damage hook: wearer-hurt traits may reduce (or alter) the damage. Returns the new damage. */
	public static float onLivingDamagePre(LivingEntity wearer, DamageSource source, float damage) {
		// This is the one place both loaders call before damage lands on any living
		// entity, so traits that read pre-hit state take their note from here - for
		// every hit, since each one has to set or clear that note.
		TraitDispatch.beforeDamage(wearer);

		if (damage <= 0.0f) {
			return damage;
		}

		float incoming = damage;
		List<ItemStack> worn = wornLootArmor(wearer);
		for (ItemStack stack : worn) {
			damage = TraitDispatch.wearerHurt(stack, wearer, source, damage);
		}
		damage = Math.max(0.0f, damage);

		// Counted here and not after the hit: a killing hit has dropped the armor by then.
		// Nobody loses more than the health they have left, whatever the hit was worth.
		float left = wearer.getHealth() + wearer.getAbsorptionAmount();
		float taken = Math.min(damage, left);
		if (!worn.isEmpty()) {
			ModStat.DAMAGE_TAKEN.award(wearer, taken);
			ModStat.DAMAGE_PREVENTED.award(wearer, Math.max(0.0f, Math.min(incoming, left) - taken));
		}
		if (isGearMelee(source)) {
			ModStat.DAMAGE_DEALT.award(source.getEntity(), taken);
		}

		return damage;
	}

	/** Damage an attacker deals in person with settled loot gear in hand: not a projectile, not a reflected hit. */
	private static boolean isGearMelee(DamageSource source) {
		return source.getEntity() instanceof LivingEntity attacker && source.getDirectEntity() == attacker
				&& !source.is(DamageTypes.THORNS) && attacker.getMainHandItem().getItem() instanceof LootItem
				&& !LootUtils.isRolling(attacker.getMainHandItem());
	}

	/** Post-damage hook: armor earns XP by soaking hits, mirroring tools earning XP per block/swing. */
	public static void onLivingDamagePost(LivingEntity wearer, float inflictedDamage) {
		if (inflictedDamage <= 0.0f) {
			return;
		}

		// One hit teaches the armor at most a full health bar. The reported damage is
		// not capped at the wearer's health: /kill and Executioner's finishing blow pass
		// Float.MAX_VALUE, which used to round to Integer.MAX_VALUE XP.
		int xp = Math.max(1, Math.round(Math.min(inflictedDamage, wearer.getMaxHealth())));
		for (ItemStack stack : wornLootArmor(wearer)) {
			LootUtils.addXp(stack, wearer, xp);
		}
	}

	/**
	 * Durability hook for a single armor piece about to take damage. Returns the
	 * (possibly reduced) durability damage after Unbreaking rolls.
	 *
	 * <p>The slot gate lives here rather than in the shims because the two loaders
	 * deliver very different scopes: NeoForge's ArmorHurtEvent fires only for armor
	 * slots, while Fabric's stand-in mixin hooks every ItemStack.hurtAndBreak. Without
	 * it, a loot armor piece damaged outside an armor slot got Unbreaking on Fabric
	 * only.
	 */
	public static float onArmorHurt(LivingEntity wearer, ItemStack stack, EquipmentSlot slot,
			float durabilityDamage) {
		if (slot == null || slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
			return durabilityDamage;
		}

		// instanceof next: on Fabric this hooks EVERY ItemStack.hurtAndBreak.
		if (!(stack.getItem() instanceof LootArmorItem)) {
			return durabilityDamage;
		}

		if (wearer.level().isClientSide()) {
			return durabilityDamage;
		}

		float owed = TraitDispatch.armorDurability(stack, wearer.level(), durabilityDamage);
		ModStat.DURABILITY_SAVED.award(wearer, (int) durabilityDamage - (int) owed);
		return owed;
	}
}
