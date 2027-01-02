package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.LootUtils;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Fills in a trait description's placeholders from the trait's effects, at its level.
 *
 * <pre>
 * {seconds}           the field of the first effect that has one: 4, 2.5
 * {1.seconds}         the same field of the second effect (they count from 0)
 * {1.0.seconds}       of the first effect inside the second, which is a group
 * {amount_max}        a part of a number that follows something in the game
 * {when_0_below}      a bound of the first check in a list of them
 * {share:percent}     0.25 as 25; {share:percent.1} as 25.0
 * {tier:roman}        2 as II
 * {distance:.1}       always one decimal: 8.0
 * </pre>
 */
final class TraitText {

	private static final Pattern PLACEHOLDER = Pattern
			.compile("\\{(?:(\\d+(?:\\.\\d+)*)\\.)?([a-z_][a-z0-9_]*)(?::(percent(?:\\.\\d)?|roman|\\.\\d))?}");

	private TraitText() {
	}

	/** @param field where the template is from, to name it if it is wrong */
	static String fill(String field, String template, List<TraitEffect> effects) {
		if (template.indexOf('{') < 0) {
			return template;
		}
		return PLACEHOLDER.matcher(template).replaceAll(match -> {
			Object value = find(match.group(1), match.group(2), effects);
			if (value == null) {
				throw new JsonParseException(field + ": " + match.group() + " is not a value of any of the trait's effects");
			}
			return Matcher.quoteReplacement(format(value, match.group(3)));
		});
	}

	@Nullable
	private static Object find(@Nullable String index, String name, List<? extends TraitEffect> effects) {
		if (index != null) {
			String[] path = index.split("\\.", 2);
			// Longer than any list is.
			int i = path[0].length() > 6 ? Integer.MAX_VALUE : Integer.parseInt(path[0]);
			if (i >= effects.size()) {
				return null;
			}
			return path.length == 1 ? effects.get(i).described(name) : find(path[1], name, effects.get(i).children);
		}
		for (TraitEffect effect : effects) {
			Object value = effect.described(name);
			if (value == null) {
				value = find(null, name, effect.children);
			}
			if (value != null) {
				return value;
			}
		}
		return null;
	}

	private static String format(Object value, @Nullable String format) {
		if (!(value instanceof Number number)) {
			return value.toString();
		}
		float amount = number.floatValue();
		if (format == null) {
			return amount == Math.rint(amount) ? String.format("%.0f", amount) : Float.toString(amount);
		}
		if (format.equals("roman")) {
			return LootUtils.roman(Math.round(amount));
		}
		boolean percent = format.startsWith("percent");
		int dot = format.indexOf('.');
		String decimals = dot < 0 ? "0" : format.substring(dot + 1);
		return String.format("%." + decimals + "f", percent ? amount * 100 : amount);
	}

	/** What all of the effects have to say on a tooltip, or null. */
	@Nullable
	static Component details(List<TraitEffect> effects, @Nullable Level level) {
		return join(effects.stream().map(effect -> effect.writeDetailsToLore(level)));
	}

	@Nullable
	static Component join(Stream<Component> details) {
		return details.filter(Objects::nonNull).reduce((lines, line) -> Component.empty().append(lines).append(", ").append(line)).orElse(null);
	}
}
