package dev.marston.randomloot.loot.modifiers.effects;

import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.modifiers.TraitAction;
import dev.marston.randomloot.loot.modifiers.TraitEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Runs a datapack function as an entity, at the block that broke or else where that entity is. */
public class RunFunction extends TraitAction {
	private final Identifier function;

	public RunFunction(Trigger trigger, Identifier function) {
		super(trigger);
		this.function = function;
	}

	@Override
	protected boolean act(TraitEvent event, LivingEntity subject) {
		MinecraftServer server = event.serverLevel().getServer();
		Vec3 pos = event.at(subject);
		server.getFunctions().get(this.function).ifPresentOrElse(function -> {
			// As much permission as the server gives any datapack's function, and no chat output.
			CommandSourceStack source = server.createCommandSourceStack(event.serverLevel())
					.withPermission(server.getFunctionCompilationPermissions()).withSuppressedOutput()
					.withEntity(subject).withPosition(pos).withRotation(subject.getRotationVector());
			server.getFunctions().execute(function, source);
		}, () -> RandomLoot.LOGGER.debug("Trait {} runs {}, which is not a function", trait().tagName(), this.function));
		return true;
	}
}
