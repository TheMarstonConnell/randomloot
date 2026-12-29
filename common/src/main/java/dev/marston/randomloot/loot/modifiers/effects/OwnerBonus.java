package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.modifiers.EntityHurtModifier;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import dev.marston.randomloot.loot.modifiers.TraitEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public class OwnerBonus extends TraitEffect implements EntityHurtModifier {
	private final LevelValue damage;
	private final LevelValue speed;

	/**
	 * @param damage share of a sword's or axe's attack damage added
	 * @param speed  share of the mining speed added
	 */
	public OwnerBonus(LevelValue damage, LevelValue speed) {
		this.damage = damage;
		this.speed = speed;
	}

	@Override
	public void hurtEnemy(ItemStack itemstack, LivingEntity hurtee, LivingEntity hurter) {
		// Only apply bonus damage for swords and axes
		ToolType type = LootUtils.getToolType(itemstack);
		if (!type.equals(ToolType.SWORD) && !type.equals(ToolType.AXE)) {
			return;
		}

		// Check if hurter is the original owner
		if (!isOwner(itemstack, hurter)) {
			return;
		}

		dealBonusDamage(hurtee, hurter, attackDamage(itemstack) * at(this.damage));
	}

	/**
	 * Check if the given entity is the original owner of the tool.
	 */
	public static boolean isOwner(ItemStack stack, LivingEntity entity) {
		return LootUtils.getOwnerUUID(stack).equals(entity.getStringUUID());
	}

	/** What the owner's mining speed is multiplied by. */
	public float speedMultiplier() {
		return 1.0f + at(this.speed);
	}
}
