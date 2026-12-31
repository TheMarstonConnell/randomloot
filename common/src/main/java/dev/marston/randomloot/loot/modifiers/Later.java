package dev.marston.randomloot.loot.modifiers;

import java.util.ArrayList;
import java.util.List;

/** What trait effects put off to the end of the server tick. Server thread only. */
public final class Later {
	private static List<Runnable> waiting = new ArrayList<>();

	private Later() {
	}

	static void run(Runnable task) {
		waiting.add(task);
	}

	public static void onServerTick() {
		if (waiting.isEmpty()) {
			return;
		}
		// What a task puts off in turn waits for the next tick.
		List<Runnable> tasks = waiting;
		waiting = new ArrayList<>();
		tasks.forEach(Runnable::run);
	}

	public static void onServerStopping() {
		waiting.clear();
	}
}
