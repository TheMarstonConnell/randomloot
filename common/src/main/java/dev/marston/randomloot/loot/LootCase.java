package dev.marston.randomloot.loot;

import com.mojang.serialization.MapCodec;
import dev.marston.randomloot.RandomLoot;
import dev.marston.randomloot.loot.modifiers.Modifier;
import dev.marston.randomloot.platform.Services;
import dev.marston.randomloot.stats.ModStat;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DispenseBehavior;
import net.minecraft.core.dispenser.DropItemDispenseBehavior;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import org.jetbrains.annotations.NotNull;

public class LootCase extends Item {

	/**
	 * Since 26.4 dispenser behavior is data: the case's {@code dispense_behavior} component
	 * points at {@code data/randomloot/dispense_behavior/case.json}, which names this type.
	 */
	public static final ResourceKey<List<DispenseBehavior>> DISPENSE = ResourceKey.create(Registries.DISPENSE_BEHAVIOR,
			Identifier.fromNamespaceAndPath(RandomLoot.MODID, "case"));

	public static final Supplier<MapCodec<OpenCaseDispenseBehavior>> OPEN_CASE = Services.REG
			.register(Registries.DISPENSE_BEHAVIOR_TYPE, "open_case", () -> OpenCaseDispenseBehavior.MAP_CODEC);

	/** Classloads the class so the dispense behavior type above registers. */
	public static void init() {
	}

	public static final class OpenCaseDispenseBehavior implements DispenseBehavior {
		public static final OpenCaseDispenseBehavior INSTANCE = new OpenCaseDispenseBehavior();
		public static final MapCodec<OpenCaseDispenseBehavior> MAP_CODEC = MapCodec.unit(INSTANCE);

		private OpenCaseDispenseBehavior() {
		}

		@Override
		public DispenseResult execute(@NotNull BlockSource source, @NotNull ItemStack stack) {
			Direction direction = source.state().getValue(DispenserBlock.FACING);
			Position position = DispenserBlock.getDispensePosition(source);

			ItemStack gear = LootUtils.dispenseCase(source.level(), source.pos());

			DropItemDispenseBehavior.spawnItem(source.level(), gear, 6, direction, position);

			return DispenseResult.success(ItemStack.EMPTY);
		}

		@Override
		public MapCodec<OpenCaseDispenseBehavior> codec() {
			return MAP_CODEC;
		}
	}

	public LootCase(Properties p) {
		super(p.stacksTo(1).dispensed(DISPENSE));
	}

	@Override
	public boolean isFoil(@NotNull ItemStack stack) {
		return true;
	}

	@Override
	public @NotNull InteractionResult use(@NotNull Level level, Player player, @NotNull InteractionHand hand) {
		ItemStack lootCase = player.getItemInHand(hand);
		boolean consumeCase = !player.getAbilities().instabuild;

		Modifier.TrackEntityParticle(level, player, ParticleTypes.CLOUD);

		if (!level.isClientSide() && player instanceof ServerPlayer sPlayer) {
			ItemStack gear = LootUtils.openCase(sPlayer);
			// The gear is fully decided here; the roll only delays the reveal while the
			// texture wheel spins. Dispensed gear (OpenCaseDispenseBehavior above) skips the roll:
			// item entities never inventory-tick, so they could not settle on the ground.
			LootUtils.startRoll(gear, level.getGameTime() + LootUtils.ROLL_TICKS);
			if (consumeCase) {
				// The case stacks to 1, so the new gear takes its slot directly
				// instead of landing in the first free inventory slot.
				player.setItemInHand(hand, gear);
			} else if (!player.getInventory().add(gear)) {
				// Creative keeps the case in hand, so the gear goes to the inventory.
				player.drop(gear, false, Prediction.PREDICTED);
			}
		} else if (consumeCase) {
			lootCase.shrink(1); // client prediction; the server replaces the stack above
		}

		// Awards the single ITEM_USED stat for the case. LootUtils.openCase reads this
		// exact stat to size the loot "goodness" curve, so it must only be counted once,
		// and only after the case has been opened.
		player.awardStat(Stats.ITEM_USED.get(this));
		if (player instanceof ServerPlayer sPlayer) {
			ModStat.syncProgress(sPlayer);
		}

		return InteractionResult.SUCCESS;
	}
}
