package dev.drygo.tally.client.hud;

import dev.drygo.tally.Tally;
import dev.drygo.tally.api.BoardLayout;
import dev.drygo.tally.api.LeaderboardRow;
import dev.drygo.tally.api.RowIcon;
import dev.drygo.tally.client.board.ClientBoard;
import dev.drygo.tally.client.board.ClientBoardManager;
import dev.drygo.tally.client.theme.BoardTheme;
import dev.drygo.tally.client.theme.TextureSizes;
import dev.drygo.tally.client.theme.ThemeLoader;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.Identifier;

import org.joml.Matrix3x2fStack;

import java.util.List;

public final class LeaderboardHud implements HudElement {
	private static final String ELLIPSIS = "...";

	// A player skin is 64x64, with the head's front face at (8,8) and its hat overlay at (40,8).
	private static final int SKIN_SIZE = 64;
	private static final int FACE_SIZE = 8;
	private static final int FACE_U = 8;
	private static final int HAT_U = 40;
	private static final int FACE_V = 8;

	private final RowAnimation animation = new RowAnimation();

	public static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.SCOREBOARD, Tally.id("leaderboard"),
				new LeaderboardHud());
	}

	@Override
	public void render(DrawContext context, RenderTickCounter tickCounter) {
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

		animation.update(board.boardId(), layout, tickCounter.getDynamicDeltaTicks());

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
				? context.getScaledWindowWidth() - scaledWidth - HudPlacement.offsetX
				: HudPlacement.offsetX;
		float y = (context.getScaledWindowHeight() - scaledHeight) / 2.0F + HudPlacement.offsetY;

		Matrix3x2fStack matrices = context.getMatrices();
		matrices.pushMatrix();
		matrices.translate(x, y);
		matrices.scale(HudPlacement.scale, HudPlacement.scale);

		if (drawHeader) {
			float headerX = switch (theme.header().align()) {
				case LEFT -> 0.0F;
				case CENTER -> (boardWidth - headerWidth) / 2.0F;
				case RIGHT -> boardWidth - headerWidth;
			};

			drawHeader(context, theme.header().texture(), headerTexture, headerX, headerScale);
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

		matrices.popMatrix();
	}

	private void drawRow(DrawContext context, BoardTheme theme, BoardLayout.Entry entry,
	                     TextureSizes.Size rowTexture, float x, float y, float scale,
	                     float alpha, long value) {
		Matrix3x2fStack matrices = context.getMatrices();
		matrices.pushMatrix();
		matrices.translate(x, y);
		matrices.scale(scale, scale);

		// Everything below is in source-texture pixels, the space the theme is written in.
		int tint = tint(alpha);
		Identifier texture = theme.rows().forState(entry.state());
		context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F,
				rowTexture.width(), rowTexture.height(), rowTexture.width(), rowTexture.height(), tint);

		LeaderboardRow row = entry.row();
		drawIcon(context, theme.icon(), row.icon(), tint);

		BoardTheme.Slots slots = theme.slotsFor(entry.state());
		TextRenderer textRenderer = MinecraftClient.getInstance().textRenderer;

		drawText(context, textRenderer, slots.rank(), Integer.toString(row.rank()), rowTexture.width(), alpha);
		drawText(context, textRenderer, slots.name(), row.name(), rowTexture.width(), alpha);
		// A display string cannot be counted up, so only a plain value animates.
		drawText(context, textRenderer, slots.score(),
				row.hasDisplay() ? row.display() : Long.toString(value), rowTexture.width(), alpha);

		matrices.popMatrix();
	}

	private void drawIcon(DrawContext context, BoardTheme.IconSlot slot, RowIcon icon, int tint) {
		if (!slot.visible()) {
			return;
		}

		switch (icon) {
			case RowIcon.None ignored -> {
			}
			case RowIcon.Texture team -> {
				Identifier texture = TextureSizes.resolve(team.identifier());

				if (texture == null) {
					return;
				}

				TextureSizes.Size size = TextureSizes.get(texture);

				if (size.usable()) {
					context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, slot.x(), slot.y(),
							0.0F, 0.0F, slot.size(), slot.size(), size.width(), size.height(),
							size.width(), size.height(), tint);
				}
			}
			case RowIcon.PlayerHead head -> {
				Identifier skin = skinOf(head);

				if (skin == null) {
					// Not in the tab list, so there is no cached skin. A core that ranks entries
					// which may be offline should send them a TEXTURE icon instead.
					return;
				}

				context.drawTexture(RenderPipelines.GUI_TEXTURED, skin, slot.x(), slot.y(),
						FACE_U, FACE_V, slot.size(), slot.size(), FACE_SIZE, FACE_SIZE, SKIN_SIZE, SKIN_SIZE, tint);
				context.drawTexture(RenderPipelines.GUI_TEXTURED, skin, slot.x(), slot.y(),
						HAT_U, FACE_V, slot.size(), slot.size(), FACE_SIZE, FACE_SIZE, SKIN_SIZE, SKIN_SIZE, tint);
			}
		}
	}

	private Identifier skinOf(RowIcon.PlayerHead head) {
		if (MinecraftClient.getInstance().getNetworkHandler() == null) {
			return null;
		}

		PlayerListEntry entry = MinecraftClient.getInstance().getNetworkHandler().getPlayerListEntry(head.uuid());

		return entry == null ? null : entry.getSkinTextures().body().texturePath();
	}

	private void drawText(DrawContext context, TextRenderer textRenderer, BoardTheme.TextSlot slot,
	                      String text, int rowWidth, float alpha) {
		if (!slot.visible() || text.isEmpty()) {
			return;
		}

		// A negative x measures from the right edge, so a score stays pinned there whatever the
		// theme's row width is.
		int anchorX = slot.x() >= 0 ? slot.x() : rowWidth + slot.x();

		int width = textRenderer.getWidth(text);
		float squeeze = 1.0F;

		if (slot.maxWidth().isPresent() && width > slot.maxWidth().get()) {
			int maxWidth = slot.maxWidth().get();

			if (slot.overflow() == BoardTheme.Overflow.ELLIPSIS) {
				text = textRenderer.trimToWidth(text, maxWidth - textRenderer.getWidth(ELLIPSIS)) + ELLIPSIS;
				width = textRenderer.getWidth(text);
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

		Matrix3x2fStack matrices = context.getMatrices();
		matrices.pushMatrix();
		matrices.translate(textX, slot.y());
		matrices.scale(squeeze, 1.0F);

		context.drawText(textRenderer, text, 0, 0, fade(slot.color(), alpha), slot.shadow());

		matrices.popMatrix();
	}

	private void drawHeader(DrawContext context, Identifier texture, TextureSizes.Size size,
	                        float x, float scale) {
		Matrix3x2fStack matrices = context.getMatrices();
		matrices.pushMatrix();
		matrices.translate(x, 0.0F);
		matrices.scale(scale, scale);

		context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, 0, 0, 0.0F, 0.0F,
				size.width(), size.height(), size.width(), size.height());

		matrices.popMatrix();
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
