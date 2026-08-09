package dev.drygo.tally.client.theme;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.drygo.tally.api.RowState;

import net.minecraft.util.Identifier;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

// Five textures and the coordinates of the four things drawn on them, loaded from
// assets/<namespace>/tally/themes/<name>.json. See docs/THEME.md.
//
// Every coordinate is in source texture pixels, never screen pixels: the renderer scales the whole
// row by rowHeight / texture height, so a designer works in the PNG's own space and the board
// scales as one piece without distorting.
public record BoardTheme(int rowHeight, int rowGap, Header header, RowTextures rows,
                         IconSlot icon, TextSlot rank, TextSlot name, TextSlot score,
                         Map<RowState, StateOverrides> overrides) {
	public static final Codec<BoardTheme> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.optionalFieldOf("row_height", 20).forGetter(BoardTheme::rowHeight),
			Codec.INT.optionalFieldOf("row_gap", 1).forGetter(BoardTheme::rowGap),
			Header.CODEC.fieldOf("header").forGetter(BoardTheme::header),
			RowTextures.CODEC.fieldOf("rows").forGetter(BoardTheme::rows),
			IconSlot.CODEC.optionalFieldOf("icon", IconSlot.HIDDEN).forGetter(BoardTheme::icon),
			TextSlot.CODEC.optionalFieldOf("rank", TextSlot.HIDDEN).forGetter(BoardTheme::rank),
			TextSlot.CODEC.optionalFieldOf("name", TextSlot.HIDDEN).forGetter(BoardTheme::name),
			TextSlot.CODEC.optionalFieldOf("score", TextSlot.HIDDEN).forGetter(BoardTheme::score),
			Codec.unboundedMap(ThemeCodecs.ofEnum(RowState.values()), StateOverrides.CODEC)
					.optionalFieldOf("overrides", Map.of()).forGetter(BoardTheme::overrides)
	).apply(instance, BoardTheme::new));

	public Slots slotsFor(RowState state) {
		StateOverrides override = overrides.get(state);

		if (override == null) {
			return new Slots(rank, name, score);
		}

		return new Slots(
				rank.with(override.rank()),
				name.with(override.name()),
				score.with(override.score()));
	}

	public record Slots(TextSlot rank, TextSlot name, TextSlot score) {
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

	// size 0 draws no icon.
	public record IconSlot(int x, int y, int size) {
		public static final IconSlot HIDDEN = new IconSlot(0, 0, 0);

		public static final Codec<IconSlot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("x", 0).forGetter(IconSlot::x),
				Codec.INT.optionalFieldOf("y", 0).forGetter(IconSlot::y),
				Codec.INT.optionalFieldOf("size", 0).forGetter(IconSlot::size)
		).apply(instance, IconSlot::new));

		public boolean visible() {
			return size > 0;
		}
	}

	// x is relative to the row's left edge; negative measures from the right edge, which keeps a
	// right-aligned score pinned as the board scales. Empty maxWidth means unlimited. color is
	// ARGB. A slot left out of the JSON is not visible and is not drawn.
	public record TextSlot(int x, int y, Align align, Optional<Integer> maxWidth, Overflow overflow,
	                       int color, boolean shadow, boolean visible) {
		public static final TextSlot HIDDEN = new TextSlot(0, 0, Align.LEFT, Optional.empty(),
				Overflow.ELLIPSIS, 0xFFFFFFFF, true, false);

		public static final Codec<TextSlot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.INT.optionalFieldOf("x", 0).forGetter(TextSlot::x),
				Codec.INT.optionalFieldOf("y", 0).forGetter(TextSlot::y),
				ThemeCodecs.ofEnum(Align.values()).optionalFieldOf("align", Align.LEFT).forGetter(TextSlot::align),
				Codec.INT.optionalFieldOf("max_width").forGetter(TextSlot::maxWidth),
				ThemeCodecs.ofEnum(Overflow.values()).optionalFieldOf("overflow", Overflow.ELLIPSIS)
						.forGetter(TextSlot::overflow),
				ThemeCodecs.COLOR.optionalFieldOf("color", 0xFFFFFFFF).forGetter(TextSlot::color),
				Codec.BOOL.optionalFieldOf("shadow", true).forGetter(TextSlot::shadow)
		).apply(instance, (x, y, align, maxWidth, overflow, color, shadow) ->
				new TextSlot(x, y, align, maxWidth, overflow, color, shadow, true)));

		TextSlot with(Optional<SlotOverride> override) {
			if (override.isEmpty() || !visible) {
				return this;
			}

			SlotOverride slot = override.get();

			return new TextSlot(x, y, align, maxWidth, overflow,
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
