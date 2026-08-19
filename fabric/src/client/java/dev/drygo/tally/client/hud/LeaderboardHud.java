package dev.drygo.tally.client.hud;

import dev.drygo.tally.api.BoardLayout;
import dev.drygo.tally.api.LeaderboardRow;
import dev.drygo.tally.api.RowIcon;
import dev.drygo.tally.client.board.ClientBoard;
import dev.drygo.tally.client.board.ClientBoardManager;
import dev.drygo.tally.client.theme.BoardTheme;
import dev.drygo.tally.client.theme.TextureSizes;
import dev.drygo.tally.client.theme.ThemeLoader;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

// Draws the visible board. Every raw Minecraft drawing call lives in HudDraw and every skin lookup
// in PlayerSkins, so porting to another Minecraft version means rewriting those, not this.
public final class LeaderboardHud {
	private static final String ELLIPSIS = "...";

	// A player skin is 64x64, with the head's front face at (8,8) and its hat overlay at (40,8).
	private static final int SKIN_SIZE = 64;
	private static final int FACE_SIZE = 8;
	private static final int FACE_U = 8;
	private static final int HAT_U = 40;
	private static final int FACE_V = 8;

	// How dark an icon's drop shadow lands. Vanilla text shadow sits near a quarter brightness;
	// icons are solid shapes rather than glyphs, so they need less to read as a shadow.
	private static final float SHADOW_ALPHA = 0.55F;

	// Straight down, not the diagonal vanilla uses for text: on a row of stacked icons a diagonal
	// reads as the artwork being off-centre rather than as a shadow.
	private static final int SHADOW_OFFSET = 1;

	private final RowAnimation animation = new RowAnimation();

	public void render(DrawContext context, float deltaTicks) {
		ClientBoard board = ClientBoardManager.visible();

		if (board == null) {
			return;
		}

		List<BoardLayout.Entry> layout = board.layout();

		if (layout.isEmpty()) {
			return;
		}

		BoardTheme theme = ThemeLoader.get(board.themeId());

		if (theme == null) {
			return;
		}

		TextureSizes.Size rowTexture = TextureSizes.get(theme.rows().normal());

		if (!rowTexture.usable()) {
			return;
		}

		animation.update(board.boardId(), layout, deltaTicks);

		// Height is fixed by the theme, width follows from the texture's aspect ratio, so a row is
		// never stretched.
		float rowScale = (float) theme.rowHeight() / rowTexture.height();
		float rowWidth = rowTexture.width() * rowScale;

		TextureSizes.Size headerTexture = TextureSizes.get(theme.header().texture());
		boolean drawHeader = headerTexture.usable();
		float headerScale = drawHeader ? (float) theme.header().height() / headerTexture.height() : 0.0F;
		float headerWidth = drawHeader ? headerTexture.width() * headerScale : 0.0F;
		float headerBlock = drawHeader ? theme.header().height() + theme.header().gap() : 0.0F;

		float boardWidth = Math.max(rowWidth, headerWidth);
		float boardHeight = headerBlock
				+ layout.size() * theme.rowHeight()
				+ Math.max(0, layout.size() - 1) * theme.rowGap();

		// The theme's scale sizes the artwork, the player's scales whatever the theme chose. They
		// multiply rather than override: a designer doubling their board must not undo someone's
		// accessibility setting.
		float scale = theme.scale() * HudPlacement.scale;

		// Anchoring happens in screen space, so the board's own scale has to be applied to its size
		// here — otherwise a scaled-up board hangs off the right edge.
		float scaledWidth = boardWidth * scale;
		float scaledHeight = boardHeight * scale;

		float x = HudPlacement.anchor == HudPlacement.Anchor.RIGHT
				? HudDraw.screenWidth(context) - scaledWidth - HudPlacement.offsetX
				: HudPlacement.offsetX;
		float y = (HudDraw.screenHeight(context) - scaledHeight) / 2.0F + HudPlacement.offsetY;

		HudDraw.push(context, x, y, scale);

		if (drawHeader) {
			float headerX = switch (theme.header().align()) {
				case LEFT -> 0.0F;
				case CENTER -> (boardWidth - headerWidth) / 2.0F;
				case RIGHT -> boardWidth - headerWidth;
			};

			HudDraw.push(context, headerX, 0.0F, headerScale);
			HudDraw.texture(context, theme.header().texture(), 0, 0,
					headerTexture.width(), headerTexture.height(), tint(1.0F));
			HudDraw.pop(context);
		}

		float rowX = (boardWidth - rowWidth) / 2.0F;
		float rowPitch = theme.rowHeight() + theme.rowGap();

		for (BoardLayout.Entry entry : layout) {
			String entryId = entry.row().entryId();

			// The slot is a float: a row halfway through a move sits between two slots.
			float rowY = headerBlock + animation.slotOf(entryId) * rowPitch;

			drawRow(context, theme, entry, board.membersOf(entryId), rowTexture, rowX, rowY, rowScale,
					animation.alphaOf(entryId), animation.valueOf(entryId, entry.row().value()));
		}

		HudDraw.pop(context);
	}

	private void drawRow(DrawContext context, BoardTheme theme, BoardLayout.Entry entry, List<UUID> members,
	                     TextureSizes.Size rowTexture, float x, float y, float scale,
	                     float alpha, long value) {
		HudDraw.push(context, x, y, scale);

		// Everything below is in source-texture pixels, the space the theme is written in.
		int tint = tint(alpha);
		LeaderboardRow row = entry.row();

		// One pass over the theme's rules gives the row texture, an icon the theme may want to
		// impose, and the three text slots, all with every matching rule already folded in.
		BoardTheme.Resolved resolved = theme.resolve(row.entryId(), entry.state());

		HudDraw.texture(context, resolved.texture(), 0, 0, rowTexture.width(), rowTexture.height(), tint);

		// Member heads replace the icon where there are any. A row with nobody on it — a solo
		// entry, or any row before the roster lands — keeps its own icon, so the column is never
		// left half empty.
		boolean drewMembers = drawMembers(context, theme.members(), theme.icon(), members,
				rowTexture.width(), tint, alpha);

		if (!drewMembers) {
			drawIcon(context, theme.icon(), row.icon(), resolved.icon(), tint, alpha);
		}

		// Bare numbers: any ordinal marker or unit is the theme's to add, through its format.
		drawText(context, resolved.rank(), Integer.toString(row.rank()), rowTexture.width(), alpha);

		// Heads can stand in for the name as well as the icon. Tied to whether heads were really
		// drawn, so a row that fell back to its icon keeps the name that identifies it.
		if (!drewMembers || !theme.members().hidesName()) {
			drawText(context, resolved.name(), row.name(), rowTexture.width(), alpha);
		}
		// A display string cannot be counted up, so only a plain value animates.
		drawText(context, resolved.score(),
				row.hasDisplay() ? row.display() : Long.toString(value), rowTexture.width(), alpha);

		HudDraw.pop(context);
	}

	// True when this row's icon slot has been spoken for. Deliberately not conditional on the
	// skins having loaded: whether a row shows heads or a logo must not flicker with the state of
	// a cache.
	private boolean drawMembers(DrawContext context, BoardTheme.MemberSlot slot, BoardTheme.IconSlot icon,
	                            List<UUID> members, int rowWidth, int tint, float alpha) {
		if (!slot.visible()) {
			return false;
		}

		// An entry with nobody on it is not a short team, it is a row that has no team at all —
		// a solo player among teams, or any row before the roster lands. Those keep their icon
		// and their name rather than drawing a row of placeholders.
		if (members.isEmpty()) {
			return false;
		}

		// Falling back to the icon slot's position is what makes the plain case a true
		// replacement: the heads land where the team logo was.
		int declaredX = slot.x().orElse(icon.x());
		int y = slot.y().orElse(icon.y());

		// Same rule the text slots follow: a negative x measures from the right edge, so a row of
		// heads stays pinned there whatever the theme's row width is.
		int anchorX = declaredX >= 0 ? declaredX : rowWidth + declaredX;

		// The row is as wide as the theme's places, not as the team, so a team of two and a team
		// of six anchor identically and whatever sits beside them never shifts.
		int x = switch (slot.align()) {
			case LEFT -> anchorX;
			case CENTER -> anchorX - slot.width() / 2;
			case RIGHT -> anchorX - slot.width();
		};

		// Every shadow before every head, rather than shadow-then-head per member: with a gap of
		// zero the next head's shadow would otherwise be painted over the previous head.
		if (slot.shadow()) {
			paintMemberRow(context, slot, members, x, y + SHADOW_OFFSET, shadowTint(alpha));
		}

		paintMemberRow(context, slot, members, x, y, tint);

		return true;
	}

	// Draws every place the theme asked for, in order. A place with no head to put in it — past
	// the end of a short team, or a member whose skin this client has never seen — takes the
	// theme's fallback, and nothing at all if it did not name one.
	private void paintMemberRow(DrawContext context, BoardTheme.MemberSlot slot, List<UUID> members,
	                            int x, int y, int tint) {
		int pitch = slot.size() + slot.gap();

		for (int place = 0; place < slot.max(); place++) {
			Identifier skin = place < members.size() ? PlayerSkins.skinOf(members.get(place)) : null;
			int placeX = x + place * pitch;

			if (skin != null) {
				paintHead(context, skin, placeX, y, slot.size(), tint);
			} else if (slot.fallback().isPresent()) {
				paintTexture(context, slot.fallback().get(), placeX, y, slot.size(), tint);
			}
		}
	}

	private void drawIcon(DrawContext context, BoardTheme.IconSlot slot, RowIcon icon,
	                      Optional<Identifier> themeIcon, int tint, float alpha) {
		if (!slot.visible()) {
			return;
		}

		if (slot.shadow()) {
			// The same artwork one pixel below, tinted to a black silhouette. The row's fade is
			// folded in, so an icon appearing does not drag a hard shadow in behind it.
			paintIcon(context, slot, icon, themeIcon, slot.x(), slot.y() + SHADOW_OFFSET, shadowTint(alpha));
		}

		paintIcon(context, slot, icon, themeIcon, slot.x(), slot.y(), tint);
	}

	private void paintIcon(DrawContext context, BoardTheme.IconSlot slot, RowIcon icon,
	                       Optional<Identifier> themeIcon, int x, int y, int tint) {
		// A rule naming an icon wins over whatever the core sent: the theme is the side that knows
		// what art this board is supposed to be wearing.
		if (themeIcon.isPresent()) {
			paintTexture(context, themeIcon.get(), x, y, slot.size(), tint);
			return;
		}

		if (icon instanceof RowIcon.Texture team) {
			Identifier texture = TextureSizes.resolve(team.identifier());

			if (texture != null) {
				paintTexture(context, texture, x, y, slot.size(), tint);
			}

			return;
		}

		if (icon instanceof RowIcon.PlayerHead head) {
			Identifier skin = PlayerSkins.skinOf(head.uuid());

			if (skin != null) {
				paintHead(context, skin, x, y, slot.size(), tint);
			}
		}
	}

	private void paintTexture(DrawContext context, Identifier texture, int x, int y, int size, int tint) {
		TextureSizes.Size source = TextureSizes.get(texture);

		if (source.usable()) {
			HudDraw.scaled(context, texture, x, y, size, source.width(), source.height(), tint);
		}
	}

	private void paintHead(DrawContext context, Identifier skin, int x, int y, int size, int tint) {
		HudDraw.region(context, skin, x, y, FACE_U, FACE_V, size, FACE_SIZE, SKIN_SIZE, tint);
		HudDraw.region(context, skin, x, y, HAT_U, FACE_V, size, FACE_SIZE, SKIN_SIZE, tint);
	}

	private void drawText(DrawContext context, BoardTheme.TextSlot slot, String text, int rowWidth, float alpha) {
		if (!slot.visible() || text.isEmpty()) {
			return;
		}

		// Before measuring, so max_width and the overflow policy apply to what is actually drawn.
		// After the emptiness check, so a slot with nothing to show does not draw a bare suffix.
		text = slot.apply(text);

		// An empty format is how a theme switches a slot off while keeping its position written
		// down: "" swallows the value whatever the core sends. Caught here so it costs no matrix
		// push and no measuring, twelve times a frame.
		if (text.isEmpty()) {
			return;
		}

		// A negative x measures from the right edge, so a score stays pinned there whatever the
		// theme's row width is.
		int anchorX = slot.x() >= 0 ? slot.x() : rowWidth + slot.x();

		int width = HudDraw.textWidth(text);
		float squeeze = 1.0F;

		if (slot.maxWidth().isPresent() && width > slot.maxWidth().get()) {
			int maxWidth = slot.maxWidth().get();

			if (slot.overflow() == BoardTheme.Overflow.ELLIPSIS) {
				int room = maxWidth - HudDraw.textWidth(ELLIPSIS);

				// A max_width narrower than the ellipsis itself would ask trimToWidth for a
				// negative width and then draw the ellipsis past the limit anyway. Below that
				// point there is no room to signal the truncation, so it just truncates.
				text = room > 0 ? HudDraw.trimToWidth(text, room) + ELLIPSIS : HudDraw.trimToWidth(text, maxWidth);
				width = HudDraw.textWidth(text);
			} else {
				squeeze = (float) maxWidth / width;
				width = maxWidth;
			}
		}

		int textX = switch (slot.align()) {
			case LEFT -> anchorX;
			case CENTER -> anchorX - width / 2;
			case RIGHT -> anchorX - width;
		};

		HudDraw.push(context, textX, slot.y(), squeeze, 1.0F);
		HudDraw.text(context, text, 0, 0, fade(slot.color(), alpha), slot.shadow());
		HudDraw.pop(context);
	}

	// White with alpha in the top byte: a full-alpha tint leaves the texture untouched.
	private static int tint(float alpha) {
		return (alphaByte(alpha) << 24) | 0x00FFFFFF;
	}

	// Zero in every colour channel multiplies the artwork down to black, so whatever shape the icon
	// has becomes its own shadow. Partly transparent, or heads would drop a hard square.
	private static int shadowTint(float alpha) {
		return alphaByte(alpha * SHADOW_ALPHA) << 24;
	}

	private static int fade(int argb, float alpha) {
		int faded = Math.round(((argb >>> 24) & 0xFF) * clamp(alpha));

		return (faded << 24) | (argb & 0x00FFFFFF);
	}

	private static int alphaByte(float alpha) {
		return Math.round(clamp(alpha) * 255.0F);
	}

	private static float clamp(float alpha) {
		return Math.max(0.0F, Math.min(1.0F, alpha));
	}
}
