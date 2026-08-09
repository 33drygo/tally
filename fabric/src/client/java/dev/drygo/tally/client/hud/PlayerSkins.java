package dev.drygo.tally.client.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// Everything that reads the client's player cache, isolated because it keeps moving: SkinTextures
// changed package, its texture used to be an Identifier rather than an AssetInfo.TextureAsset, and
// authlib 7 turned GameProfile into a record, so getId() became id().
public final class PlayerSkins {
	private PlayerSkins() {
	}

	// Whoever is in the tab list. Used to give preview rows real heads so head rendering is
	// exercised rather than assumed.
	public static List<UUID> knownPlayers() {
		if (MinecraftClient.getInstance().getNetworkHandler() == null) {
			return List.of();
		}

		List<UUID> uuids = new ArrayList<>();

		for (PlayerListEntry entry : MinecraftClient.getInstance().getNetworkHandler().getPlayerList()) {
			uuids.add(entry.getProfile().id());
		}

		return uuids;
	}

	// Null when the player is not in the tab list, which is where the client caches skins. A core
	// that ranks entries for people who may be offline should send them a TEXTURE icon instead.
	public static Identifier skinOf(UUID uuid) {
		if (MinecraftClient.getInstance().getNetworkHandler() == null) {
			return null;
		}

		PlayerListEntry entry = MinecraftClient.getInstance().getNetworkHandler().getPlayerListEntry(uuid);

		return entry == null ? null : entry.getSkinTextures().body().texturePath();
	}
}
