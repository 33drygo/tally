package dev.drygo.tally.client.theme;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

// Parses whatever themes the dev client's resource packs contain, so a typo in one is a failed
// build rather than a board that silently falls back to tally:default three seconds before a
// preview. run/ is gitignored and absent on CI, where this simply skips.
class RunPackThemeTest {
	// :fabric:test runs with the subproject as its working directory.
	private static final Path PACKS = Path.of("run", "resourcepacks");

	@Test
	void everyThemeInTheDevResourcePacksParses() throws IOException {
		Assumptions.assumeTrue(Files.isDirectory(PACKS), "no dev resource packs to check");

		List<Path> themes = new ArrayList<>();

		try (Stream<Path> files = Files.walk(PACKS)) {
			files.filter(path -> path.getParent() != null && path.getParent().endsWith(Path.of("tally", "themes")))
					.filter(path -> path.toString().endsWith(".json"))
					.forEach(themes::add);
		}

		Assumptions.assumeFalse(themes.isEmpty(), "no themes in the dev resource packs");

		for (Path theme : themes) {
			try (Reader reader = Files.newBufferedReader(theme)) {
				// getOrThrow rather than a soft check: a partial result would mean the board draws
				// with half the theme silently dropped, which is the failure worth catching here.
				BoardTheme parsed = BoardTheme.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader))
						.getOrThrow(error -> new AssertionError(theme + " is malformed: " + error));

				assertTrue(parsed.rowHeight() > 0, theme + " has a row_height of " + parsed.rowHeight());
			}
		}
	}
}
