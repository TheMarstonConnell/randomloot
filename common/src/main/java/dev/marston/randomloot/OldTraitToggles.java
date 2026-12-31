package dev.marston.randomloot;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Carries over the trait toggles of config files from before {@link Config#DISABLED_TRAITS}:
 * they had a line per trait, {@code critical_enabled = false}, in a section of their own.
 * The config library deletes keys it does not know as it loads a file, so without this
 * every trait a player had switched off would come back on.
 */
public final class OldTraitToggles {

    /** The file's name on both loaders. */
    public static final String FILE = RandomLoot.MODID + "-common.toml";

    private static final String SECTION = "Modifiers Enabled";
    private static final String SUFFIX = "_enabled";

    private OldTraitToggles() {
    }

    /**
     * Adds the traits an old file switches off to its {@code disabledTraits}. The old lines
     * stay for the config library to clear out. Call it before the config is registered.
     *
     * @param configs  the folder the config file is in
     * @param defaults the folder a missing config file is copied from, where a modpack may
     *                 ship an old one. That file itself is never changed
     * @throws IllegalStateException if there are traits to carry over and the file cannot be
     *                               written. The config must not be registered then
     */
    public static void carryOver(Path configs, Path defaults) {
        Path file = configs.resolve(FILE);
        Path source = Files.exists(file) ? file : defaults.resolve(FILE);
        if (!Files.exists(source)) {
            return;
        }
        CommentedConfig config;
        try (Reader reader = Files.newBufferedReader(source)) {
            config = new TomlParser().parse(reader);
        } catch (IOException | RuntimeException e) {
            // The config library deals with a file it cannot read, and says so.
            RandomLoot.LOGGER.error("Could not look for old trait toggles in {}", source, e);
            return;
        }
        Set<String> switchedOff = switchedOff(config);
        if (switchedOff.isEmpty()) {
            return;
        }

        List<String> setting = List.of(Config.DISABLED_TRAITS.group().section(), Config.DISABLED_TRAITS.key());
        Set<Object> disabled = new LinkedHashSet<>();
        if (config.get(setting) instanceof List<?> already) {
            disabled.addAll(already);
        }
        disabled.addAll(switchedOff);
        config.set(setting, List.copyOf(disabled));
        try {
            Files.createDirectories(configs);
            new TomlWriter().write(config, file, WritingMode.REPLACE_ATOMIC);
        } catch (IOException | RuntimeException e) {
            // Going on would let the config library delete the old lines, and switch the traits back on.
            throw new IllegalStateException("Could not write " + file + ", which has to be updated to keep these traits"
                    + " switched off: " + switchedOff + ". Check that the file and its folder can be written to", e);
        }
        RandomLoot.LOGGER.info("Carried the traits switched off in {} over to {}: {}", source,
                Config.DISABLED_TRAITS.key(), switchedOff);
    }

    private static Set<String> switchedOff(CommentedConfig config) {
        Set<String> tags = new LinkedHashSet<>();
        if (config.get(List.of(SECTION)) instanceof UnmodifiableConfig toggles) {
            for (UnmodifiableConfig.Entry toggle : toggles.entrySet()) {
                if (toggle.getKey().endsWith(SUFFIX) && Boolean.FALSE.equals(toggle.getValue())) {
                    tags.add(toggle.getKey().substring(0, toggle.getKey().length() - SUFFIX.length()));
                }
            }
        }
        return tags;
    }
}
