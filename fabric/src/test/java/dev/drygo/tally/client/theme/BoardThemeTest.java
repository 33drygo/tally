package dev.drygo.tally.client.theme;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import dev.drygo.tally.api.RowState;

import net.minecraft.util.Identifier;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Parses themes the way the loader does and asks what a row would end up wearing. No game is
// started: a theme is a plain Mojang codec, and rule precedence is the part with no visible
// symptom until it is wrong in front of an audience.
class BoardThemeTest {
	private static final String ROWS = """
			"header": { "texture": "myevent:tally/header.png" },
			"rows": { "normal": "myevent:tally/row.png", "eliminated": "myevent:tally/row_out.png",
			          "self": "myevent:tally/row_self.png" }
			""";

	private static BoardTheme parse(String body) {
		return BoardTheme.CODEC
				.parse(JsonOps.INSTANCE, JsonParser.parseString("{" + ROWS + "," + body + "}"))
				.getOrThrow(error -> new AssertionError("theme did not parse: " + error));
	}

	private static Identifier texture(String path) {
		return Identifier.of("myevent", "textures/tally/" + path);
	}

	@Test
	void withNoRulesARowWearsTheTextureForItsState() {
		BoardTheme theme = parse("\"overrides\": []");

		assertEquals(texture("row.png"), theme.resolve("red", RowState.NORMAL).texture());
		assertEquals(texture("row_out.png"), theme.resolve("red", RowState.ELIMINATED).texture());
		// self_eliminated is not shipped, so it falls back to self.
		assertEquals(texture("row_self.png"), theme.resolve("red", RowState.SELF_ELIMINATED).texture());
	}

	// The case the whole precedence system exists for: one team with its own elimination art,
	// every other team sharing one.
	@Test
	void aRuleNamingBothATeamAndAStateBeatsOneNamingOnlyTheState() {
		BoardTheme theme = parse("""
				"overrides": [
				  { "when": { "eliminated": true }, "row": "myevent:tally/shared_out.png" },
				  { "when": { "entry": "red", "eliminated": true }, "row": "myevent:tally/red_out.png" }
				]
				""");

		assertEquals(texture("red_out.png"), theme.resolve("red", RowState.ELIMINATED).texture());
		assertEquals(texture("shared_out.png"), theme.resolve("blue", RowState.ELIMINATED).texture());

		// Neither rule matches a row that is not eliminated.
		assertEquals(texture("row.png"), theme.resolve("red", RowState.NORMAL).texture());
	}

	@Test
	void droppingTheSpecificRuleFallsBackToTheSharedOne() {
		BoardTheme theme = parse("""
				"overrides": [ { "when": { "eliminated": true }, "row": "myevent:tally/shared_out.png" } ]
				""");

		assertEquals(texture("shared_out.png"), theme.resolve("red", RowState.ELIMINATED).texture());
	}

	// Order in the file decides only between rules that pin down the same number of things.
	@Test
	void equallySpecificRulesAreBrokenByFileOrder() {
		BoardTheme theme = parse("""
				"overrides": [
				  { "when": { "entry": "red" }, "row": "myevent:tally/red.png" },
				  { "when": { "eliminated": true }, "row": "myevent:tally/out.png" }
				]
				""");

		assertEquals(texture("out.png"), theme.resolve("red", RowState.ELIMINATED).texture());

		BoardTheme reversed = parse("""
				"overrides": [
				  { "when": { "eliminated": true }, "row": "myevent:tally/out.png" },
				  { "when": { "entry": "red" }, "row": "myevent:tally/red.png" }
				]
				""");

		assertEquals(texture("red.png"), reversed.resolve("red", RowState.ELIMINATED).texture());
	}

	@Test
	void eliminatedAndSelfCoverBothOfTheStatesTheyAppearIn() {
		BoardTheme theme = parse("""
				"overrides": [ { "when": { "entry": "red", "eliminated": true },
				                 "row": "myevent:tally/red_out.png" } ]
				""");

		// One rule, both eliminated states — which is the reason the condition is not a RowState.
		assertEquals(texture("red_out.png"), theme.resolve("red", RowState.ELIMINATED).texture());
		assertEquals(texture("red_out.png"), theme.resolve("red", RowState.SELF_ELIMINATED).texture());
		assertEquals(texture("row_self.png"), theme.resolve("red", RowState.SELF).texture());
	}

	@Test
	void aRuleSetsOnlyWhatItNames() {
		BoardTheme theme = parse("""
				"name": { "x": 30, "color": "#FFFFFF", "shadow": true },
				"overrides": [ { "when": { "entry": "red" }, "name": { "color": "#FF0000" } } ]
				""");

		BoardTheme.Resolved red = theme.resolve("red", RowState.NORMAL);

		assertEquals(0xFFFF0000, red.name().color());
		// Untouched by the rule, and so is the row texture it said nothing about.
		assertEquals(30, red.name().x());
		assertTrue(red.name().shadow());
		assertEquals(texture("row.png"), red.texture());
	}

	@Test
	void aRuleCanImposeAnIconAndAnEmptyOneLeavesTheRowsAlone() {
		BoardTheme theme = parse("""
				"overrides": [ { "when": { "entry": "red" }, "icon": "myevent:tally/logo_red.png" } ]
				""");

		assertEquals(texture("logo_red.png"), theme.resolve("red", RowState.NORMAL).icon().orElseThrow());
		assertTrue(theme.resolve("blue", RowState.NORMAL).icon().isEmpty());
	}

	@Test
	void anEmptyConditionMatchesEveryRow() {
		BoardTheme theme = parse("""
				"overrides": [ { "when": {}, "row": "myevent:tally/every.png" } ]
				""");

		assertEquals(texture("every.png"), theme.resolve("red", RowState.NORMAL).texture());
		assertEquals(texture("every.png"), theme.resolve("blue", RowState.SELF_ELIMINATED).texture());
	}

	// Themes written before rules existed keep working.
	@Test
	void theOlderMapShapeStillParsesAndStillApplies() {
		BoardTheme theme = parse("""
				"name": { "color": "#FFFFFF" },
				"overrides": { "eliminated": { "name": { "color": "#FF5555" } },
				               "self": { "name": { "color": "#00FF88" } } }
				""");

		assertEquals(0xFFFF5555, theme.resolve("red", RowState.ELIMINATED).name().color());
		assertEquals(0xFF00FF88, theme.resolve("red", RowState.SELF).name().color());
		assertEquals(0xFFFFFFFF, theme.resolve("red", RowState.NORMAL).name().color());
		// A state key means that state alone, so self_eliminated is not caught by either.
		assertEquals(0xFFFFFFFF, theme.resolve("red", RowState.SELF_ELIMINATED).name().color());
	}

	@Test
	void aFormatWrapsTheValueAndDefaultsToTheValueAlone() {
		BoardTheme theme = parse("""
				"rank": { "format": "%s." },
				"score": { "x": -4 }
				""");

		assertEquals("4.", theme.rank().apply("4"));
		assertEquals("1200", theme.score().apply("1200"));
	}

	// How a theme switches a slot off while keeping its position written down for later.
	@Test
	void anEmptyFormatSwallowsWhateverTheCoreSends() {
		BoardTheme theme = parse("""
				"score": { "x": -5, "format": "" }
				""");

		assertEquals("", theme.score().apply("1200"));
		assertEquals("", theme.score().apply("3:41.220"));
		// Still a declared, visible slot — only its text is gone.
		assertTrue(theme.score().visible());
		assertEquals(-5, theme.score().x());
	}

	@Test
	void membersAreOffUntilTheThemeAsksForThem() {
		assertFalse(parse("\"icon\": { \"size\": 16 }").members().visible());

		BoardTheme theme = parse("""
				"icon": { "x": 3, "y": 2, "size": 16 },
				"members": { "size": 8, "gap": 1, "max": 4 }
				""");

		assertTrue(theme.members().visible());
		// Left unset, so they fall back to the icon slot's — the plain "replace the logo" case.
		assertEquals(3, theme.members().x().orElse(theme.icon().x()));
		assertEquals(2, theme.members().y().orElse(theme.icon().y()));
		// Four places of 8 with a gap of 1.
		assertEquals(35, theme.members().widthOf(4));
		assertEquals(0, theme.members().widthOf(0));
	}

	// max is a count of places, not a ceiling: the row is the same width on every entry, which is
	// what keeps the columns beside it from shifting between a team of two and a team of six.
	@Test
	void theMemberRowIsAsWideAsItsPlacesWhateverTheTeamSize() {
		BoardTheme theme = parse("""
				"members": { "size": 12, "gap": 1, "max": 4 }
				""");

		assertEquals(51, theme.members().width());
		assertEquals(theme.members().widthOf(4), theme.members().width());
	}

	@Test
	void theFallbackIsOptionalAndResolvesUnderTextures() {
		BoardTheme none = parse("\"members\": { \"size\": 10 }");

		// Not named, so an empty place stays empty — what every theme did before this existed.
		assertTrue(none.members().fallback().isEmpty());

		BoardTheme theme = parse("""
				"members": { "size": 10, "fallback": "myevent:tally/unknown.png" }
				""");

		assertEquals(texture("unknown.png"), theme.members().fallback().orElseThrow());
	}

	@Test
	void headsCanStandInForTheNameAndDoNotByDefault() {
		BoardTheme quiet = parse("""
				"members": { "size": 10, "hides_name": true }
				""");

		assertTrue(quiet.members().hidesName());

		// Off unless asked for, so a theme that only wanted heads keeps its names.
		assertFalse(parse("\"members\": { \"size\": 10 }").members().hidesName());
	}

	@Test
	void aScaleOutsideItsRangeIsRefusedRatherThanDrawnInsideOut() {
		assertTrue(BoardTheme.CODEC
				.parse(JsonOps.INSTANCE, JsonParser.parseString("{" + ROWS + ", \"scale\": 0 }"))
				.isError());
	}
}
