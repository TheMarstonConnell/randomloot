package dev.marston.randomloot;

import java.nio.file.Files;
import java.nio.file.Path;

/** Where the checkout is, for tests that read its files. */
public final class Repo {
	private Repo() {
	}

	/** {@code path} from the root of the checkout. */
	public static Path file(String path) {
		for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
			if (Files.exists(dir.resolve("settings.gradle"))) {
				return dir.resolve(path);
			}
		}
		throw new IllegalStateException("not run from inside the repository: " + Path.of("").toAbsolutePath());
	}
}
