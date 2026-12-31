package dev.marston.randomloot.loot.modifiers;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;

/**
 * One field a trait effect keeps on gear, declared where the field is: the key it is stored
 * under and the value a fresh trait starts with.
 *
 * <pre>
 * private final Stored&lt;Integer&gt; points = stored("points", 10);
 * </pre>
 *
 * <p>That line is the whole of the field's persistence. {@link Modifier} writes
 * every declared field when the trait is saved and reads it back when the trait is
 * loaded; a key missing from the gear leaves the starting value in place. So a value
 * that is on old gear stays what it is, whatever the starting value becomes later.
 *
 * @param <T> the field's type
 */
public final class Stored<T> {

	private final String key;
	private final Codec<T> codec;
	private T value;

	Stored(String key, T initial, Codec<T> codec) {
		this.key = key;
		this.value = initial;
		this.codec = codec;
	}

	String key() {
		return this.key;
	}

	public T get() {
		return this.value;
	}

	public void set(T value) {
		this.value = value;
	}

	void save(CompoundTag tag) {
		tag.store(this.key, this.codec, this.value);
	}

	void load(CompoundTag tag) {
		this.value = tag.read(this.key, this.codec).orElse(this.value);
	}
}
