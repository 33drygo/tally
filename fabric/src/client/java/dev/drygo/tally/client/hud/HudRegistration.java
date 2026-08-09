package dev.drygo.tally.client.hud;

import dev.drygo.tally.Tally;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;

// Hooks the renderer into the game's HUD. Kept apart from LeaderboardHud because this is the other
// half of what a version port rewrites: HudElementRegistry is recent, and older versions register
// through HudRenderCallback with a different signature and a different notion of frame delta.
public final class HudRegistration implements HudElement {
	private final LeaderboardHud hud = new LeaderboardHud();

	private HudRegistration() {
	}

	public static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.SCOREBOARD, Tally.id("leaderboard"),
				new HudRegistration());
	}

	@Override
	public void render(DrawContext context, RenderTickCounter tickCounter) {
		hud.render(context, tickCounter.getDynamicDeltaTicks());
	}
}
