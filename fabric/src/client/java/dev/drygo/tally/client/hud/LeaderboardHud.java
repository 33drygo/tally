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

		// Anchoring happens in screen space, so the board's own scale has to be applied to its size
		// here — otherwise a scaled-up board hangs off the right edge.
		float scaledWidth = boardWidth * HudPlacement.scale;
		float scaledHeight = boardHeight * HudPlacement.scale;

		float x = HudPlacement.anchor == HudPlacement.Anchor.RIGHT
				? HudDraw.screenWidth(context) - scaledWidth - HudPlacement.offsetX
				: HudPlacement.offsetX;
		float y = (HudDraw.screenHeight(context) - scaledHeight) / 2.0F + HudPlacement.offsetY;

		HudDraw.push(context, x, y, HudPlacement.scale);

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

			drawRow(context, theme, entry, rowTexture, rowX, rowY, rowScale,
					animation.alphaOf(entryId), animation.valueOf(entryId, entry.row().value()));
		}

		HudDraw.pop(context);
	}

	private void drawRow(DrawContext context, BoardTheme theme, BoardLayout.Entry entry,
	                     TextureSizes.Size rowTexture, float x, float y, float scale,
	                     float alpha, long value) {
		HudDraw.push(context, x, y, scale);

		// Everything below is in source-texture pixels, the space the theme is written in.
		int tint = tint(alpha);
		Identifier texture = theme.rows().forState(entry.state());
		HudDraw.texture(context, texture, 0, 0, rowTexture.width(), rowTexture.height(), tint);

		LeaderboardRow row = entry.row();
		drawIcon(context, theme.icon(), row.icon(), tint);

		BoardTheme.Slots slots = theme.slotsFor(entry.state());

		drawText(context, slots.rank(), Integer.toString(row.rank()), rowTexture.width(), alpha);
		drawText(context, slots.name(), row.name(), rowTexture.width(), alpha);
		// A display string cannot be counted up, so only a plain value animates.
		drawText(context, slots.score(),
				row.hasDisplay() ? row.display() : Long.toString(value), rowTexture.width(), alpha);

		HudDraw.pop(context);
	}

	private void drawIcon(DrawContext context, BoardTheme.IconSlot slot, RowIcon icon, int tint) {
		if (!slot.visible()) {
			return;
		}

		if (icon instanceof RowIcon.Texture team) {
			Identifier texture = TextureSizes.resolve(team.identifier());

			if (texture == null) {
				return;
			}

			TextureSizes.Size size = TextureSizes.get(texture);

			if (size.usable()) {
				HudDraw.scaled(context, texture, slot.x(), slot.y(), slot.size(),
						size.width(), size.height(), tint);
			}

			return;
		}

		if (icon instanceof RowIcon.PlayerHead head) {
			Identifier skin = PlayerSkins.skinOf(head.uuid());

			if (skin == null) {
				return;
			}

			HudDraw.region(context, skin, slot.x(), slot.y(), FACE_U, FACE_V, slot.size(), FACE_SIZE, SKIN_SIZE, tint);
			HudDraw.region(context, skin, slot.x(), slot.y(), HAT_U, FACE_V, slot.size(), FACE_SIZE, SKIN_SIZE, tint);
		}
	}

	private void drawText(DrawContext context, BoardTheme.TextSlot slot, String text, int rowWidth, float alpha) {
		if (!slot.visible() || text.isEmpty()) {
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
				text = HudDraw.trimToWidth(text, maxWidth - HudDraw.textWidth(ELLIPSIS)) + ELLIPSIS;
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
