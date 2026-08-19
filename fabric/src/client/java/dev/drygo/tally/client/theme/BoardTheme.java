package dev.drygo.tally.client.theme;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.drygo.tally.api.RowState;

import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

// Five textures and the coordinates of the four things drawn on them, loaded from
// assets/<namespace>/tally/themes/<name>.json. See docs/THEME.md.
//
// Every coordinate is in source texture pixels, never screen pixels: the renderer scales the whole
// row by rowHeight / texture height, so a designer works in the PNG's own space and the board
// scales as one piece without distorting.
public record BoardTheme(int rowHeight, int rowGap, float scale, Header header, RowTextures rows,
                         IconSlot icon, MemberSlot members, TextSlot rank, TextSlot name, TextSlot score,
                         List<RowRule> overrides) {
	public static final Codec<BoardTheme> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.optionalFieldOf("row_height", 20).forGetter(BoardTheme::rowHeight),
			Codec.INT.optionalFieldOf("row_gap", 1).forGetter(BoardTheme::rowGap),
			// The whole board at once, header and gaps included, on top of whatever row_height
			// already fixes. A range rather than a bare float so a 0 or a negative is a parse
			// error with a message, instead of a board that renders invisible or inside out.
			Codec.floatRange(0.1F, 10.0F).optionalFieldOf("scale", 1.0F).forGetter(BoardTheme::scale),
			Header.CODEC.fieldOf("header").forGetter(BoardTheme::header),
			RowTextures.CODEC.fieldOf("rows").forGetter(BoardTheme::rows),
			IconSlot.CODEC.optionalFieldOf("icon", IconSlot.HIDDEN).forGetter(BoardTheme::icon),
			MemberSlot.CODEC.optionalFieldOf("members", MemberSlot.HIDDEN).forGetter(BoardTheme::members),
			TextSlot.CODEC.optionalFieldOf("rank", TextSlot.HIDDEN).forGetter(BoardTheme::rank),
			TextSlot.CODEC.optionalFieldOf("name", TextSlot.HIDDEN).forGetter(BoardTheme::name),
			TextSlot.CODEC.optionalFieldOf("score", TextSlot.HIDDEN).forGetter(BoardTheme::score),
			RowRule.OVERRIDES_CODEC.optionalFieldOf("overrides", List.of()).forGetter(BoardTheme::overrides)
	).apply(instance, BoardTheme::new));

	public BoardTheme {
		// Sorted once, here, so resolve() can apply rules in order and let the later ones win.
		// The sort is stable, so rules of equal specificity keep the order the designer wrote them
		// in — which is exactly the tie-break the format promises.
		List<RowRule> sorted = new ArrayList<>(overrides);
		sorted.sort(Comparator.comparingInt(rule -> rule.when().specificity()));

		overrides = List.copyOf(sorted);
	}

	// Everything a single row needs, with every matching rule already folded in. Least specific
	// first, so a rule naming both an entry and a state beats one naming only the state.
	public Resolved resolve(String entryId, RowState state) {
		Identifier texture = rows.forState(state);

		if (overrides.isEmpty()) {
			return new Resolved(texture, Optional.empty(), rank, name, score);
		}

		Identifier iconTexture = null;
		TextSlot resolvedRank = rank;
		TextSlot resolvedName = name;
		TextSlot resolvedScore = score;

		for (RowRule rule : overrides) {
			if (!rule.when().matches(entryId, state)) {
				continue;
			}

			if (rule.row().isPresent()) {
				texture = rule.row().get();
			}

			if (rule.icon().isPresent()) {
				iconTexture = rule.icon().get();
			}

			resolvedRank = resolvedRank.with(rule.rank());
			resolvedName = resolvedName.with(rule.name());
			resolvedScore = resolvedScore.with(rule.score());
		}

		return new Resolved(texture, Optional.ofNullable(iconTexture), resolvedRank, resolvedName, resolvedScore);
	}

	// icon is the theme's own, which wins over whatever the core sent for that row. Empty means
	// no rule had an opinion and the row's own icon stands.
	public record Resolved(Identifier texture, Optional<Identifier> icon,
	                       TextSlot rank, TextSlot name, TextSlot score) {
	}

	// Which rows a rule applies to. Every field is optional and the ones present must all match,
	// so {} is every row and {"entry": "red", "eliminated": true} is one team in one situation.
	//
	// eliminated and self rather than the four RowStates: "red, when eliminated" is one rule this
	// way and two the other way, since it has to hold whether or not the viewer is on that team.
	public record Condition(Optional<String> entry, Optional<Boolean> eliminated, Optional<Boolean> self) {
		public static final Condition ALWAYS = new Condition(Optional.empty(), Optional.empty(), Optional.empty());

		public static final Codec<Condition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.STRING.optionalFieldOf("entry").forGetter(Condition::entry),
				Codec.BOOL.optionalFieldOf("eliminated").forGetter(Condition::eliminated),
				Codec.BOOL.optionalFieldOf("self").forGetter(Condition::self)
		).apply(instance, Condition::new));

		public boolean matches(String entryId, RowState state) {
			if (entry.isPresent() && !entry.get().equals(entryId)) {
				return false;
			}

			if (eliminated.isPresent() && eliminated.get() != state.eliminated()) {
				return false;
			}

			return self.isEmpty() || self.get() == state.mine();
		}

		// How many things the rule pins down. This is the whole priority system: more conditions
		// wins, and a designer never has to number anything or reason about file order except
		// between rules that are equally specific.
		public int specificity() {
			int conditions = 0;

			if (entry.isPresent()) {
				conditions++;
			}

			if (eliminated.isPresent()) {
				conditions++;
			}

			if (self.isPresent()) {
				conditions++;
			}

			return conditions;
		}

		static Condition ofState(RowState state) {
			return new Condition(Optional.empty(), Optional.of(state.eliminated()), Optional.of(state.mine()));
		}
	}

	// One conditional restyle. row is a single texture rather than the four-way block at the root:
	// a rule can already say which state it applies to, so spelling out four again would be two
	// ways of saying the same thing that could disagree.
	public record RowRule(Condition when, Optional<Identifier> row, Optional<Identifier> icon,
	                      Optional<SlotOverride> rank, Optional<SlotOverride> name, Optional<SlotOverride> score) {
		public static final Codec<RowRule> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Condition.CODEC.optionalFieldOf("when", Condition.ALWAYS).forGetter(RowRule::when),
				ThemeCodecs.TEXTURE.optionalFieldOf("row").forGetter(RowRule::row),
				ThemeCodecs.TEXTURE.optionalFieldOf("icon").forGetter(RowRule::icon),
				SlotOverride.CODEC.optionalFieldOf("rank").forGetter(RowRule::rank),
				SlotOverride.CODEC.optionalFieldOf("name").forGetter(RowRule::name),
				SlotOverride.CODEC.optionalFieldOf("score").forGetter(RowRule::score)
		).apply(instance, RowRule::new));

		// overrides accepts either shape. The old map keyed by row state still parses and is
		// translated into rules of two conditions, so themes written before rules existed keep
		// working and there is only one engine underneath.
		//
		// The two shapes are never mixed in one file, and the translated state conditions are
		// mutually exclusive, so the map's undefined iteration order can never decide anything.
		static final Codec<List<RowRule>> OVERRIDES_CODEC = Codec.either(
				Codec.unboundedMap(ThemeCodecs.ofEnum(RowState.values()), StateOverrides.CODEC),
				CODEC.listOf()
		).xmap(either -> either.map(RowRule::fromStates, rules -> rules), Either::right);

		private static List<RowRule> fromStates(Map<RowState, StateOverrides> states) {
			List<RowRule> rules = new ArrayList<>(states.size());

			states.forEach((state, override) -> rules.add(new RowRule(Condition.ofState(state),
					Optional.empty(), Optional.empty(),
					override.rank(), override.name(), override.score())));

			return rules;
		}
	}

	public enum Align {
		LEFT,
		CENTER,
		RIGHT
	}

	public enum Overflow {
		ELLIPSIS,
		SCALE
	}

	// Pure texture, no text drawn on it: a title belongs in the PNG, where the designer controls
	// exactly how it looks.
	//
	// align only does anything when the header's width differs from the rows'. With matching
	// widths, the normal case, it is a no-op.
	public record Header(Identifier texture, int height, Align align, int gap) {
		public static final Codec<Header> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				ThemeCodecs.TEXTURE.fieldOf("texture").forGetter(Header::texture),
				Codec.INT.optionalFieldOf("height", 24).forGetter(Header::height),
				ThemeCodecs.ofEnum(Align.values()).optionalFieldOf("align", Align.CENTER).forGetter(Header::align),
				Codec.INT.optionalFieldOf("gap", 2).forGetter(Header::gap)
		).apply(instance, Header::new));
	}

	// eliminated falls back to normal and selfEliminated to self, so a board that never eliminates
	// anyone only ships two textures.
	public record RowTextures(Identifier normal, Optional<Identifier> eliminated,
	                          Optional<Identifier> self, Optional<Identifier> selfEliminated) {
		public static final Codec<RowTextures> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				ThemeCodecs.TEXTURE.fieldOf("normal").forGetter(RowTextures::normal),
				ThemeCodecs.TEXTURE.optionalFieldOf("eliminated").forGetter(RowTextures::eliminated),
				ThemeCodecs.TEXTURE.optionalFieldOf("self").forGetter(RowTextures::self),
				ThemeCodecs.TEXTURE.optionalFieldOf("self_eliminated").forGetter(RowTextures::selfEliminated)
		).apply(instance, RowTextures::new));

		public Identifier forState(RowState state) {
			return switch (state) {
				case NORMAL -> normal;
				case ELIMINATED -> eliminated.orElse(normal);
				case SELF -> self.orElse(normal);
				case SELF_ELIMINATED -> selfEliminated.orElseGet(() -> self.orElse(normal));
			};
		}
	}

	// size 0 draws no icon. shadow paints the same silhouette one pixel straight down and defaults
	// off, so existing themes look unchanged.
	public record IconSlot(int x, int y, int size, boolean shadow) {
		public static final IconSlot HIDDEN = new IconSlot(0, 0, 0, false);

		public static final Codec<IconSlot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("x", 0).forGetter(IconSlot::x),
				Codec.INT.optionalFieldOf("y", 0).forGetter(IconSlot::y),
				Codec.INT.optionalFieldOf("size", 0).forGetter(IconSlot::size),
				Codec.BOOL.optionalFieldOf("shadow", false).forGetter(IconSlot::shadow)
		).apply(instance, IconSlot::new));

		public boolean visible() {
			return size > 0;
		}
	}

	// A row of member heads drawn where the team icon would otherwise go, for boards that rank
	// teams rather than players. Leave the block out and rosters are ignored entirely — that is
	// the whole on/off switch, and it is per theme, so two boards of one event can disagree.
	//
	// x and y default to the icon slot's, so the plain case really is a replacement: the heads
	// land exactly where the logo was. Set them to move the row somewhere else and keep the logo.
	//
	// Rows with no roster entry — a solo player among teams, or any row before the roster arrives
	// — fall back to their own icon, so a board is never left with a hole in it.
	public record MemberSlot(Optional<Integer> x, Optional<Integer> y, int size, int gap, int max,
	                         Optional<Identifier> fallback, Align align, boolean shadow,
	                         boolean hidesName, boolean declared) {
		public static final MemberSlot HIDDEN = new MemberSlot(Optional.empty(), Optional.empty(),
				0, 0, 0, Optional.empty(), Align.LEFT, false, false, false);

		public static final Codec<MemberSlot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("x").forGetter(MemberSlot::x),
				Codec.INT.optionalFieldOf("y").forGetter(MemberSlot::y),
				Codec.INT.optionalFieldOf("size", 8).forGetter(MemberSlot::size),
				Codec.INT.optionalFieldOf("gap", 1).forGetter(MemberSlot::gap),
				// How many places the row has, not just a ceiling: every one of them is drawn, so
				// the row is the same width on every entry and the columns beside it line up.
				// Fixed size rather than shrinking to fit, for the same reason.
				Codec.INT.optionalFieldOf("max", 4).forGetter(MemberSlot::max),
				// Drawn in a place with no head to put in it — a member past the end of a short
				// team, or one whose skin this client has never seen. Left out, the place stays
				// empty, which is what every theme written before this did.
				ThemeCodecs.TEXTURE.optionalFieldOf("fallback").forGetter(MemberSlot::fallback),
				ThemeCodecs.ofEnum(Align.values()).optionalFieldOf("align", Align.LEFT).forGetter(MemberSlot::align),
				Codec.BOOL.optionalFieldOf("shadow", false).forGetter(MemberSlot::shadow),
				// A row of heads already says who the entry is, so the name beside them is often
				// just noise. Only on the rows that actually drew heads: one that fell back to its
				// icon keeps its name, which is then the only thing identifying it.
				Codec.BOOL.optionalFieldOf("hides_name", false).forGetter(MemberSlot::hidesName)
		).apply(instance, (x, y, size, gap, max, fallback, align, shadow, hidesName) ->
				new MemberSlot(x, y, size, gap, max, fallback, align, shadow, hidesName, true)));

		// declared says the theme wrote the block at all; the rest says it asked for something
		// that can actually be drawn.
		public boolean visible() {
			return declared && size > 0 && max > 0;
		}

		// Total width of a row of count places, in source texture pixels. Every entry draws max
		// of them, so this is the same on every row of the board.
		public int widthOf(int count) {
			return count <= 0 ? 0 : count * size + (count - 1) * gap;
		}

		public int width() {
			return widthOf(max);
		}
	}

	// x is relative to the row's left edge; negative measures from the right edge, which keeps a
	// right-aligned score pinned as the board scales. Empty maxWidth means unlimited. color is
	// ARGB. A slot left out of the JSON is not visible and is not drawn.
	//
	// format wraps the value the slot draws: "%s." on rank gives "4.", "%s pts" on score gives
	// "1200 pts". It belongs to the theme rather than to the renderer, which used to hard-code an
	// ordinal suffix no board could opt out of, and to the theme rather than to the core, which
	// would otherwise have to spell out the same suffix on every row of every snapshot.
	public record TextSlot(int x, int y, Align align, Optional<Integer> maxWidth, Overflow overflow,
	                       String format, int color, boolean shadow, boolean visible) {
		// The whole value, unadorned. A format naming it more than once repeats it.
		public static final String PLACEHOLDER = "%s";

		public static final TextSlot HIDDEN = new TextSlot(0, 0, Align.LEFT, Optional.empty(),
				Overflow.ELLIPSIS, PLACEHOLDER, 0xFFFFFFFF, true, false);

		public static final Codec<TextSlot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("x", 0).forGetter(TextSlot::x),
				Codec.INT.optionalFieldOf("y", 0).forGetter(TextSlot::y),
				ThemeCodecs.ofEnum(Align.values()).optionalFieldOf("align", Align.LEFT).forGetter(TextSlot::align),
				Codec.INT.optionalFieldOf("max_width").forGetter(TextSlot::maxWidth),
				ThemeCodecs.ofEnum(Overflow.values()).optionalFieldOf("overflow", Overflow.ELLIPSIS)
						.forGetter(TextSlot::overflow),
				Codec.STRING.optionalFieldOf("format", PLACEHOLDER).forGetter(TextSlot::format),
				ThemeCodecs.COLOR.optionalFieldOf("color", 0xFFFFFFFF).forGetter(TextSlot::color),
				Codec.BOOL.optionalFieldOf("shadow", true).forGetter(TextSlot::shadow)
		).apply(instance, (x, y, align, maxWidth, overflow, format, color, shadow) ->
				new TextSlot(x, y, align, maxWidth, overflow, format, color, shadow, true)));

		// Plain substitution, never String.format: a stray specifier in someone's theme would
		// otherwise throw mid-frame, and the substituted value is not rescanned for placeholders
		// of its own.
		public String apply(String value) {
			return format.replace(PLACEHOLDER, value);
		}

		TextSlot with(Optional<SlotOverride> override) {
			if (override.isEmpty() || !visible) {
				return this;
			}

			SlotOverride slot = override.get();

			return new TextSlot(x, y, align, maxWidth, overflow, format,
					slot.color().orElse(color), slot.shadow().orElse(shadow), true);
		}
	}

	public record StateOverrides(Optional<SlotOverride> rank, Optional<SlotOverride> name,
	                             Optional<SlotOverride> score) {
		public static final Codec<StateOverrides> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				SlotOverride.CODEC.optionalFieldOf("rank").forGetter(StateOverrides::rank),
				SlotOverride.CODEC.optionalFieldOf("name").forGetter(StateOverrides::name),
				SlotOverride.CODEC.optionalFieldOf("score").forGetter(StateOverrides::score)
		).apply(instance, StateOverrides::new));
	}

	// Colour and shadow only. Moving text around per state would let a board's own rows disagree
	// about where their columns are.
	public record SlotOverride(Optional<Integer> color, Optional<Boolean> shadow) {
		public static final Codec<SlotOverride> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				ThemeCodecs.COLOR.optionalFieldOf("color").forGetter(SlotOverride::color),
				Codec.BOOL.optionalFieldOf("shadow").forGetter(SlotOverride::shadow)
		).apply(instance, SlotOverride::new));
	}

	static final class ThemeCodecs {
		// Paths are relative to textures/, so a theme says myevent:tally/elytra/row.png for
		// assets/myevent/textures/tally/elytra/row.png. The rule itself lives in TextureSizes, so
		// team icons off the wire and theme textures cannot drift apart.
		static final Codec<Identifier> TEXTURE = Identifier.CODEC.xmap(
				TextureSizes::underTextures,
				TextureSizes::withoutTextures);

		static final Codec<Integer> COLOR = Codec.STRING.comapFlatMap(raw -> {
			String hex = raw.startsWith("#") ? raw.substring(1) : raw;

			try {
				long value = Long.parseLong(hex, 16);

				// #RRGGBB is the common case and means fully opaque; #AARRGGBB is taken as given.
				return DataResult.success(hex.length() > 6 ? (int) value : (int) (0xFF000000L | value));
			} catch (NumberFormatException e) {
				return DataResult.error(() -> "not a hex colour: " + raw);
			}
		}, color -> String.format("#%08X", color));

		static <E extends Enum<E>> Codec<E> ofEnum(E[] values) {
			return Codec.STRING.comapFlatMap(raw -> {
				for (E value : values) {
					if (value.name().equalsIgnoreCase(raw)) {
						return DataResult.success(value);
					}
				}

				return DataResult.error(() -> "unknown value '" + raw + "'");
			}, value -> value.name().toLowerCase(Locale.ROOT));
		}

		private ThemeCodecs() {
		}
	}
}
