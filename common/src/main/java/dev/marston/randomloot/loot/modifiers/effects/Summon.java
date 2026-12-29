package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.advancements.ModCriteria;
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
	protected void act(Event event, LivingEntity subject) {
		Vec3 pos = event.broken() != null ? event.pos() : subject.position();
		Entity summoned = this.entity.create(event.level(), null, BlockPos.containing(pos),
				EntitySpawnReason.MOB_SUMMONED, false, false);
		if (summoned != null) {
			summoned.setPos(pos.x, pos.y, pos.z);
			event.level().addFreshEntity(summoned);
			ModCriteria.traitUsed(event.holder(), trait());
		}
	}
}
