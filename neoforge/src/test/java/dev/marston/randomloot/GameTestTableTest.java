package dev.marston.randomloot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.marston.randomloot.gametest.GameTestTable;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.gametest.framework.GameTestHelper;
import org.junit.jupiter.api.Test;

/**
 * The gametest table is the only place a shared gametest is listed, so a body that
 * never got a row would simply not run on either loader. These checks need no world.
 */
class GameTestTableTest {

	@Test
	void everyBodyHasARow() throws IOException {
		// A body is a public static void method taking only the helper, in any class of the package.
		// A row cannot be traced back to its method, so this compares counts.
		Path dir = Path.of("").toAbsolutePath();
		while (!Files.exists(dir.resolve("settings.gradle"))) {
			dir = dir.getParent();
		}
		List<String> bodies;
		try (Stream<Path> files = Files.list(dir.resolve("common/src/main/java/dev/marston/randomloot/gametest"))) {
			bodies = files.map(file -> file.getFileName().toString().replace(".java", ""))
					.flatMap(GameTestTableTest::bodiesOf).sorted().toList();
		}

		assertEquals(bodies.size(), GameTestTable.rows().size(),
				"there are " + bodies.size() + " test bodies but the gametest table has "
						+ GameTestTable.rows().size() + " rows. Add a row to GameTestTable for the new body,"
						+ " or make it private if it is a helper. Bodies: " + bodies);
	}

	private static Stream<String> bodiesOf(String name) {
		try {
			return Arrays.stream(Class.forName("dev.marston.randomloot.gametest." + name).getDeclaredMethods())
					.filter(GameTestTableTest::isBody).map(method -> name + "." + method.getName());
		} catch (ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
	}

	@Test
	void rowNamesAreUniqueIdentifierPaths() {
		Set<String> seen = new HashSet<>();
		for (GameTestTable.Row row : GameTestTable.rows()) {
			assertTrue(row.name().matches("[a-z0-9_]+"), "not a snake_case test name: " + row.name());
			assertTrue(seen.add(row.name()), "two rows share the name " + row.name());
			assertTrue(row.maxTicks() > 0, row.name() + " needs a positive tick limit");
		}
	}

	private static boolean isBody(Method method) {
		return Modifier.isPublic(method.getModifiers())
				&& Modifier.isStatic(method.getModifiers())
				&& method.getReturnType() == void.class
				&& Arrays.equals(method.getParameterTypes(), new Class<?>[] { GameTestHelper.class });
	}
}
