package dev.marston.randomloot.loot.modifiers;

import com.google.gson.JsonParseException;
import dev.marston.randomloot.loot.LootUtils;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills in a trait description's placeholders from the trait's effects, at its level.
 *
 * <pre>
 * {seconds}           the field of the first effect that has one: 4, 2.5
 * {1.seconds}         the same field of the second effect (they count from 0)
 * {share:percent}     0.25 as 25; {share:percent.1} as 25.0
 * {tier:roman}        2 as II
 * {distance:.1}       always one decimal: 8.0
 * </pre>
 */
final class TraitText {

	private static final Pattern PLACEHOLDER = Pattern
			.compile("\\{(?:(\\d+)\\.)?([a-z_]+)(?::(percent(?:\\.\\d)?|roman|\\.\\d))?}");

	private TraitText() {
	}

	static String fill(String template, List<TraitEffect> effects) {
		if (template.indexOf('{') < 0) {
			return template;
		}
		return PLACEHOLDER.matcher(template).replaceAll(match -> {
			Object value = find(match.group(1), match.group(2), effects);
			if (value == null) {
				throw new JsonParseException("description: " + match.group() + " is not a value of any of the trait's effects");
			}
			return Matcher.quoteReplacement(format(value, match.group(3)));
		});
	}

	@Nullable
	private static Object find(@Nullable String index, String name, List<TraitEffect> effects) {
		if (index != null) {
			int i = Integer.parseInt(index);
			return i < effects.size() ? effects.get(i).described(name) : null;
		}
		for (TraitEffect effect : effects) {
			Object value = effect.described(name);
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
}
