package dev.drygo.tally.client.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import org.joml.Matrix3x2fStack;

// Every Minecraft drawing call the leaderboard makes, in one place.
//
// This is the file that breaks when the game changes: drawTexture took no RenderPipeline before
// 1.21.6, and getMatrices() returned a 3D MatrixStack rather than Matrix3x2fStack. Porting to
// another Minecraft version means rewriting this class and PlayerSkins, not the renderer.
public final class HudDraw {
	private HudDraw() {
	}

	public static void push(DrawContext context, float x, float y, float scale) {
		Matrix3x2fStack matrices = context.getMatrices();
		matrices.pushMatrix();
		matrices.translate(x, y);
		matrices.scale(scale, scale);
	}

	public static void push(DrawContext context, float x, float y, float scaleX, float scaleY) {
		Matrix3x2fStack matrices = context.getMatrices();
		matrices.pushMatrix();
		matrices.translate(x, y);
		matrices.scale(scaleX, scaleY);
	}

	public static void pop(DrawContext context) {
		context.getMatrices().popMatrix();
	}

	// Draws the whole texture at its own size, tinted. Callers scale through the matrix, so the
	// destination always matches the source.
	public static void texture(DrawContext context, Identifier texture, int x, int y, int width, int height, int tint) {
		context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, x, y, 0.0F, 0.0F,
				width, height, width, height, tint);
	}

	// Draws a square region of a larger texture, scaled to size. Used for skin faces.
	public static void region(DrawContext context, Identifier texture, int x, int y, float u, float v,
	                          int size, int regionSize, int textureSize, int tint) {
		context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, x, y, u, v,
				size, size, regionSize, regionSize, textureSize, textureSize, tint);
	}

	// Draws a texture scaled to an arbitrary destination size.
	public static void scaled(DrawContext context, Identifier texture, int x, int y, int size,
	                          int sourceWidth, int sourceHeight, int tint) {
		context.drawTexture(RenderPipelines.GUI_TEXTURED, texture, x, y, 0.0F, 0.0F,
				size, size, sourceWidth, sourceHeight, sourceWidth, sourceHeight, tint);
	}

	public static void text(DrawContext context, String text, int x, int y, int color, boolean shadow) {
		context.drawText(textRenderer(), text, x, y, color, shadow);
	}

	public static int textWidth(String text) {
		return textRenderer().getWidth(text);
	}

	public static String trimToWidth(String text, int maxWidth) {
		return textRenderer().trimToWidth(text, maxWidth);
	}

	public static int screenWidth(DrawContext context) {
		return context.getScaledWindowWidth();
	}

	public static int screenHeight(DrawContext context) {
		return context.getScaledWindowHeight();
	}

	private static TextRenderer textRenderer() {
		return MinecraftClient.getInstance().textRenderer;
	}
}
