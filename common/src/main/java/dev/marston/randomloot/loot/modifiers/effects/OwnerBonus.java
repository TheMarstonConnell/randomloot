package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.loot.LootItem;
import dev.marston.randomloot.loot.modifiers.HeldSpeedModifier;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.LootUtils;
import dev.marston.randomloot.loot.ToolType;
import dev.marston.randomloot.loot.modifiers.LevelValue;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public class OwnerBonus extends TraitAction implements HeldSpeedModifier {
	private final LevelValue damage;
	private final LevelValue speed;

	/**
	 * @param damage share of a sword's or axe's attack damage added
	 * @param speed  share of the mining speed added
	 */
	public OwnerBonus(Trigger trigger, LevelValue damage, LevelValue speed) {
		super(trigger);
		this.damage = damage;
		this.speed = speed;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity hurtee) {
		// Only apply bonus damage for swords and axes
		ToolType type = LootUtils.getToolType(event.gear());
		if (event.gear().getItem() instanceof LootItem && !type.equals(ToolType.SWORD) && !type.equals(ToolType.AXE)) {
			return false;
		}

		// Check if hurter is the original owner
		if (!isOwner(event.gear(), event.holder())) {
			return false;
		}

		return dealBonusDamage(hurtee, event.holder(), weaponDamage(event) * at(this.damage));
	}

	/**
	 * Check if the given entity is the original owner of the tool.
	 */
	public static boolean isOwner(ItemStack stack, LivingEntity entity) {
		return LootUtils.getOwnerUUID(stack).equals(entity.getStringUUID());
	}

	@Override
	public float heldSpeed(ItemStack tool, LivingEntity holder) {
		return isOwner(tool, holder) ? 1.0f + at(this.speed) : 1.0f;
	}
}
