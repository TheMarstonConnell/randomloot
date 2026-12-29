package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.advancements.ModCriteria;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Summons an entity: where the block broke, or else where the target is. */
public class Summon extends TraitAction {
	private final EntityType<?> entity;

	public Summon(Trigger trigger, EntityType<?> entity) {
		super(trigger);
		this.entity = entity;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		Vec3 pos = event.at(subject);
		Entity summoned = this.entity.create(event.serverLevel(), null, BlockPos.containing(pos),
				EntitySpawnReason.MOB_SUMMONED, false, false);
		if (summoned == null) {
			return false;
		}
		summoned.setPos(pos.x, pos.y, pos.z);
		event.serverLevel().addFreshEntity(summoned);
		ModCriteria.traitUsed(event.holder(), trait());
		return true;
	}
}
