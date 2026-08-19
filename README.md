# Tally

A client-side leaderboard HUD for Minecraft events.

Tally holds no event logic. It is **transport and rendering**: an external core — a Fabric mod or
a Paper plugin — owns the data and pushes it over a custom payload channel, and the client draws
it from textures supplied by the server's resource pack. One client mod serves every event, each
with its own art.

- Up to **12 rows**, plus a header that sits outside that budget.
- A dynamic **elimination zone** of up to 4 rows pinned to the bottom. With zero eliminated it is
  simply a top, so the zone can grow live as an event approaches its cut.
- The viewer's own row is substituted in when it would otherwise be off screen — it replaces a
  row rather than adding one.
- Rows carry either a **team texture** or the **player's head**, per row — or, for a board that
  ranks teams, a **row of its members' heads**, which the theme turns on and the core feeds with
  a roster.
- Rows **slide** to their new position and scores **count up** between snapshots, so smoothness
  costs no extra packets.

## Modules

| module | what it is |
|---|---|
| `api` | plain Java 17: the wire format, the data model and the layout derivation. No Minecraft, no Netty |
| `fabric` | the Fabric mod, 1.21.11 — one jar carrying both sides, split by `splitEnvironmentSourceSets()` |
| `paper` | the Paper plugin, loads on 1.20.1 through 1.21.x |

The root project carries no build script on purpose: Loom is applied by `fabric` alone, so building
the two published modules never provisions Minecraft.

`api` targets **Java 17**, not 21, because the Paper plugin shades it and has to load on
1.20.1–1.20.4 servers. Raising it breaks those silently.

## Using Tally from an event core

One tag publishes both, so there is no ordering to remember:

```gradle
repositories { maven { url 'https://jitpack.io' } }

dependencies {
    // Fabric core.
    compileOnly 'com.github.33drygo.tally:api:1.0.6'

    // Paper core. Carries the api classes too, unrelocated, so this one line is enough.
    compileOnly 'com.github.33drygo.tally:paper:1.0.6'
}
```

`compileOnly` on both sides: Tally already ships these classes, and pulling them in at runtime
would give you a second copy. A Paper core also wants `depend: [Tally]` in its `plugin.yml`.

Driving a board from a Fabric core:

```java
TallyServer.addListener(new TallyRequestListener() {
    @Override public void onHello(ServerPlayerEntity player, int version) { push(player); }
    @Override public void onSyncRequest(ServerPlayerEntity player, String board) { push(player); }
});

// Called only when the visible view changes, capped at a few hertz.
void broadcast(MinecraftServer server) {
    seq++;
    List<ServerPlayerEntity> players = server.getPlayerManager().getPlayerList();

    // ranking() is the full list, already sorted the way you want it shown. BoardView cuts it
    // down to the best 12-E plus the worst E without ever repeating an entry.
    TallyServer.sendSnapshot(players, BoardView.of("main", seq, ranking(), eliminationCount()));

    for (ServerPlayerEntity player : players) {
        TallyServer.sendSelf(player, "main", seq, rowFor(player));  // null row = spectator
    }
}

// Only when a team's line-up actually changes — never from broadcast(). A theme that draws
// member heads reads this; one that draws team textures ignores it.
void rosterChanged(MinecraftServer server) {
    TallyServer.sendRoster(server.getPlayerManager().getPlayerList(),
            new TallyS2CPacket.BoardRoster("main", membersByTeam()));  // Map<String, List<UUID>>
}
```

## Porting the mod to another Minecraft version

`api` and `paper` need no work: one is plain Java, the other speaks Bukkit. A 1.20.1 client would
talk to the same plugin over the same bytes.

Inside `fabric`, everything the game keeps breaking is confined to these files. Nothing else in
the mod is version-specific:

| file | what breaks |
|---|---|
| `client/hud/HudDraw.java` | drawing primitives and the matrix stack |
| `client/hud/PlayerSkins.java` | skin textures and `GameProfile` |
| `client/hud/HudRegistration.java` | the HUD hook and the frame delta |
| `network/TallyPayload.java`, `TallyNetworking.java` | `CustomPayload`, absent before 1.20.5 |
| `client/theme/TextureSizes.java` — `underTextures`/`withoutTextures` | `Identifier.withPrefixedPath` |
| `client/theme/ThemeLoader.java` — `register()` only | the resource reload hook |
| `command/TallyCommand.java` — the `REQUIRED` constant only | the permission API |

There are three eras to port across: pre-1.20.5 has no `CustomPayload`, pre-1.21.6 draws without a
`RenderPipeline` and uses a 3D `MatrixStack`, and the HUD registry replaced `HudRenderCallback`
along the way. Stonecutter is the tool for it — with the fragile surface already this small, its
directives land in a handful of files instead of scattered through the mod.

## Documentation

- [docs/PROTOCOL.md](docs/PROTOCOL.md) — packet layouts and synchronisation rules
- [docs/THEME.md](docs/THEME.md) — the theme JSON and how a board is laid out

## Commands

`/tally` runs **on the client**, because that is where board state lives — the server knows what
it sent, only the client knows what it currently holds and draws.

| command | side | what it does |
|---|---|---|
| `/tally list` | client | every board loaded, and which one is visible |
| `/tally info <board>` | client | theme, sequence, scope, and the resolved rows with their states |
| `/tally resync <board>` | client | asks the core to resend a board |
| `/tally preview <theme> [entries] [eliminated] [self_rank]` | client | builds a fake board so a theme can be checked without running an event |
| `/tally live [interval_ticks]` | client | churns the preview's scores on a timer so rows actually move |
| `/tally stop` | client | removes the preview |
| `/tallyadmin who <player>` | server | whether a player has Tally, and which protocol version they speak |

The server tree lives under its own root on purpose. Fabric forwards a command to the server only
when the client dispatcher raises `unknownCommand` or `parseException`; an unrecognised subcommand
under a root the client owns raises `unknownArgument`, which is not forwarded. Putting them under
one root would make the server commands unreachable for anyone with the mod installed — which is
every admin who would want to run them.

`/tallyadmin` needs permission level 4. The client commands need nothing: they only touch your own
screen.

### Iterating on a theme

```
/tally preview tally:default 50 10 25
```

Fifty entries, ten facing elimination, you sitting at rank 25 — which is off screen, so your row
gets substituted into the last safe slot. Edit the resource pack, press <kbd>F3</kbd>+<kbd>T</kbd>,
run it again. Every seventh name in the fake data is deliberately overlong so overflow settings
can be seen working.

The preview also builds a fake roster of one to five members per entry, from whoever is in your
tab list, so a theme's `members` block can be seen both under its `max` and over it. Entry ids
are readable and stable — `aurora-1`, `basalt-1` — so per-entry rules like
`{"when": {"entry": "aurora-1"}}` can be tried against it.

To watch the board move rather than sit still:

```
/tally live
```

Scores drift on a timer, entries overtake each other, and the board animates the way it would
during an event. Re-running `/tally preview` cannot show this: it rebuilds the board, and a board
of entirely new entries has no previous positions to animate from.

## Building

```
./gradlew build            # all three modules, plus the api tests
./gradlew :fabric:runClient
```

The mod jar lands in `fabric/build/libs/`, the plugin jar in `paper/build/libs/` (named
`tally-paper-<version>.jar`, since `paper-1.0.0.jar` tells a server admin nothing).

Releases go through JitPack, which builds only `api` and `paper` from the tag — see
`jitpack.yml`. Tag with the same version as `mod_version` in `gradle.properties`, since JitPack
serves under the tag name.

The Paper side is `/tallyadmin`, same reasoning as above: `/tally` belongs to the client mod, and
an admin with the mod installed could never reach a server command hidden under it.

## License

CC0-1.0.
