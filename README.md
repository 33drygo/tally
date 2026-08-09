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
- Rows carry either a **team texture** or the **player's head**, per row.
- Rows **slide** to their new position and scores **count up** between snapshots, so smoothness
  costs no extra packets.

## Modules

| module | what it is |
|---|---|
| `tally-api` | plain Java: the wire format, the data model and the layout derivation. No Minecraft, no Netty |
| `fabric` | the Fabric mod — one jar carrying both sides, split by `splitEnvironmentSourceSets()` |

The root project carries no build script on purpose: Loom is applied by `fabric` alone, so
building `tally-api` never provisions Minecraft.

The Paper plugin lives in its own repository and consumes the published `tally-api`.

## Using tally-api from an event core

```gradle
repositories { maven { url 'https://jitpack.io' } }

dependencies {
    // Fabric core: compileOnly. Tally already carries the api jar-in-jar, so pulling it in at
    // runtime would give you a second copy.
    compileOnly 'com.github.33drygo.tally:tally-api:1.0.0'

    // Paper plugin: a normal dependency, shaded into your jar.
    implementation 'com.github.33drygo.tally:tally-api:1.0.0'
}
```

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
```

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

To watch the board move rather than sit still:

```
/tally live
```

Scores drift on a timer, entries overtake each other, and the board animates the way it would
during an event. Re-running `/tally preview` cannot show this: it rebuilds the board, and a board
of entirely new entries has no previous positions to animate from.

## Building

```
./gradlew build                          # both modules, plus the api tests
./gradlew :tally-api:publishToMavenLocal # for the Paper plugin to consume locally
```

Minecraft 1.21.11, Java 21. The mod jar lands in `fabric/build/libs/`.

Releases are published through JitPack, which builds `tally-api` from the tag — see
`jitpack.yml`. Tag with the same version as `mod_version` in `gradle.properties`, since JitPack
serves under the tag name.

## License

CC0-1.0.
