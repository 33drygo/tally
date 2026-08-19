# Tally wire protocol — v2

Tally holds no event logic. It is **transport and rendering**: an external core — a Fabric mod
or a Paper plugin — owns the data and pushes it to the client, which draws it.

Paper and Fabric servers emit **byte-identical packets** on the same channel, so there is a
single client implementation that neither knows nor cares which platform spoke to it.

---

## Transport

**Channel:** `tally:v1`

The channel name changes only when the **framing** does. Everything inside it is versioned by
`PROTOCOL_VERSION`, which the two sides exchange in `HELLO` / `HELLO_ACK`.

Protocol **v2** added `BOARD_ROSTER` and changed nothing else. A v1 client meets an unknown
packet id, discards that one payload and carries on — so the channel did not have to move, and
nobody is stranded mid-season. A core that wants to be careful can read
`TallyServer.protocolVersion(player)` and not send rosters to older clients at all; it makes no
difference to them either way.

That tolerance is the rule to design future packets around: **adding a packet is compatible,
changing the layout of an existing one is not.** A new field on the `row` block would be read as
the start of the next row by every client already installed.

Every packet is a single custom payload whose **first byte is the packet id**. One channel,
many packet types. This matters because Paper only exposes raw plugin messaging channels — a
leading discriminator byte is the one framing both platforms can produce identically.

**Encoding:** `DataOutputStream` / `DataInputStream`, big-endian.

| notation | meaning |
|---|---|
| `u8` | `writeByte` |
| `i32` | `writeInt` |
| `i64` | `writeLong` |
| `bool` | `writeBoolean` |
| `utf` | `writeUTF` — modified UTF-8, `u16` length prefix |

No `ByteBuf`, no `PacketByteBuf`. Those would tie `tally-api` to one platform, and the whole
point of that module is that Paper, Fabric and every event core compile against the same
classes.

---

## The `row` block

Reused by `BOARD_SNAPSHOT` and `BOARD_SELF`.

| field | type | notes |
|---|---|---|
| `entryId` | `utf` | stable identity — a player UUID or a team key |
| `rank` | `i32` | real position in the **full** ranking, 1-based |
| `name` | `utf` | already formatted by the core |
| `value` | `i64` | numeric score, so the client can animate the counter |
| `hasDisplay` | `bool` | |
| `display` | `utf` | present only when `hasDisplay`; overrides how `value` is drawn |
| `iconType` | `u8` | `0` NONE · `1` PLAYER_HEAD · `2` TEXTURE (`3` RAW is reserved) |
| `iconData` | — | PLAYER_HEAD: 2×`i64` (UUID msb, lsb) · TEXTURE: `utf` identifier · NONE: nothing |

The icon is **per row**, not per board. That covers both the TEAM and PLAYER flavours without
a board-level mode field, and lets a board mix them.

`PLAYER_HEAD` costs nothing on the wire: the client already has the skin cached and renders the
head from the UUID.

`entryId` does two jobs:

- It tells the client whether its own row is **already among the visible ones**, without leaning
  on `rank` — which stops being unique the moment a core ranks with ties (1, 2, 2, 4).
- It gives rows **stable identity across snapshots**, which is what makes it possible to
  interpolate a row sliding from one position to another. Without it, there is no way to know
  that the row at index 3 is the same entry it was a moment ago, and the board can only snap.

---

## Packets

### Server → client

| id | packet | payload |
|---|---|---|
| `0x01` | `BOARD_CREATE` | `utf boardId`, `utf themeId` |
| `0x02` | `BOARD_SNAPSHOT` | `utf boardId`, `i32 seq`, `i32 totalEntries`, `i32 eliminationCount`, `u8 rowCount`, `row[rowCount]` |
| `0x03` | `BOARD_SELF` | `utf boardId`, `i32 seq`, `bool present`, `row` (only when `present`) |
| `0x04` | `BOARD_SHOW` | `utf boardId` — empty string means show nothing |
| `0x05` | `BOARD_REMOVE` | `utf boardId` |
| `0x06` | `HELLO_ACK` | `i32 protocolVersion` |
| `0x07` | `BOARD_ROSTER` | `utf boardId`, `u8 entryCount`, `entry[entryCount]` — since v2 |

A roster `entry` is `utf entryId`, `u8 memberCount`, then `memberCount` × (`i64` UUID msb, `i64`
lsb). At most **16 members** per entry.

### Client → server

| id | packet | payload |
|---|---|---|
| `0x81` | `HELLO` | `i32 protocolVersion` |
| `0x82` | `REQUEST_SYNC` | `utf boardId` |

---

## Why snapshot and self are separate packets

`BOARD_SNAPSHOT` is **identical for every player**. The core serialises it once and broadcasts
the same `byte[]`, so its cost is O(1) in player count rather than O(n). Putting anything
per-player inside it would destroy that.

Everything personal rides in `BOARD_SELF` — roughly 50 bytes, and spectators either never
receive it or receive it with `present = false`.

**The board always renders at most 12 rows.** The `BOARD_SELF` row **replaces** one of the
snapshot's rows, it never appends a thirteenth. So 13 rows cross the wire (12 broadcast + 1
personal) and 12 are drawn; the row that occupied the replaced slot simply drops out of view.

---

## `BOARD_ROSTER` — who is on each team

A theme can draw a row of **member heads** where a team's texture would otherwise go. The heads
come from this packet, not from the rows.

It is separate from `BOARD_SNAPSHOT` for the same reason `BOARD_SELF` is: **it changes on a
different schedule.** A roster changes when someone joins or leaves a team — a handful of times
in an evening. A snapshot changes several times a second. Carrying members inside the rows would
repeat 16 bytes per member, per row, forever, to say something that almost never changes.

Send it **once after `BOARD_CREATE`**, and again only when a team's line-up actually changes.

It **replaces** the board's roster outright rather than merging, which is what makes someone
leaving a team actually disappear from it. Like the snapshot, it is identical for every player,
so encode it once and broadcast the same bytes — `TallyServer.sendRoster` does exactly that.

A roster covers **the whole ranking**, not just the twelve visible rows: which entries are on
screen changes constantly and the roster should not have to be resent when it does. The cap is
255 entries and 16 members each.

Entries the client has never heard of are kept, not discarded. The roster legitimately arrives
before the first snapshot, and it names entries that are nowhere near the visible rows.

Rows with no entry in the roster — a solo player among teams, or any row at all before the
roster lands — draw their own `RowIcon` as usual. Nothing has to be sent for them.

`REQUEST_SYNC` should be answered with the roster too, alongside `BOARD_CREATE`, the snapshot
and the self row.

---

## What the core puts in `rowCount`

The best `12-E` plus the worst `E`, in sort order, never more than 12 rows total. Use
`BoardView.of(boardId, seq, ranking, eliminationCount)` rather than slicing by hand — when the
ranking is shorter than the board the two ends overlap, and a naive slice sends the same entry
twice.

The bottom block is **the worst of the entire ranking**, not the entries sitting closest to the
cut. With 50 teams and `eliminationCount = 10`, a player sees ranks 1–8 and 47–50. The view is
discontinuous on purpose.

`eliminationCount` is the **real total** of entries in the elimination zone, not clamped. The
client clamps it to 4 for layout, and can use the true number for text like "10 teams facing
elimination".

The core sorts. The client trusts the array order and never re-sorts — that is what keeps ties
from resolving differently on the two sides.

---

## What the client derives

```
E            = min(eliminationCount, MAX_ELIMINATED)   // 4
normalSlots  = rowCount - E
eliminated(r)= r.rank > totalEntries - eliminationCount
```

The player's own row is already on screen when some visible row's `entryId` equals
`self.entryId`. In that case nothing is substituted. Otherwise:

```
if eliminated(self):  visible[normalSlots]     = self   // first of the E — the least bad
else:                 visible[normalSlots - 1] = self   // last non-eliminated row
```

Row texture, where "mine" means `row.entryId == self.entryId`:

| eliminated | mine | texture |
|---|---|---|
| yes | yes | `self_eliminated` |
| yes | no | `eliminated` |
| no | yes | `self` |
| no | no | `normal` |

**Edge cases.** With fewer than 12 entries overall,
`E = min(eliminationCount, 4, totalEntries)` and the normal block shrinks to match. With
`eliminationCount = 0` there is no elimination zone at all and the board is a plain top —
there is no separate "top mode", the elimination zone is a number that happens to be zero, and
it can grow from 0 to 4 live as an event approaches its cut without the core switching modes.

---

## Synchronisation

**Full snapshots, never deltas.** Twelve rows. A delta would save about 300 bytes and buy a
whole class of bugs where the client silently diverges with no way to notice.

**Delivery and ordering are already guaranteed.** Custom payloads ride the same TCP connection
as everything else: nothing is lost, reordered or duplicated. No acks, no retransmits.

**`seq` is monotonic per board.** The client discards anything arriving with a `seq` less than
or equal to the last one it applied.

`BOARD_SNAPSHOT` and `BOARD_SELF` are tracked as **independent seq streams**, so a core is free
to stamp the snapshot and the self rows of one update with the same number — which is the
natural thing to do, and would otherwise cause every self row to be dropped as stale.

**Self-healing.** If `BOARD_SNAPSHOT`, `BOARD_SELF` or `BOARD_SHOW` arrives for a `boardId` the
client has no theme for, it sends `REQUEST_SYNC` and the core replies with
`BOARD_CREATE` + `BOARD_SNAPSHOT` + `BOARD_SELF`. This one mechanism covers a player installing
the mod mid-match, a plugin reload, and join-time races — any desync repairs itself without
anyone noticing.

The client asks **once immediately, then on a backing-off timer** — 1s, 2s, 4s, 8s, then every
10s — for as long as the board has no theme, and stops the moment `BOARD_CREATE` arrives. A core
that misses the first request, because it reloaded or registered its listener a moment after the
player joined, is asked again; it does not have to do anything to be found. Retrying is not
capped: giving up would leave the board blank with no way back other than `/tally resync`.

A core may therefore see the same `boardId` requested more than once and should answer each time
rather than deduplicating. Answering is cheap — it is the same three packets one player already
receives on join.

**`REQUEST_SYNC` is rate limited per player**, at six requests of burst refilling one per second.
The client's own backoff never comes near that; the limit is there because the throttle lives on
the client, and a modified client simply does not run it. Requests over the limit are dropped
before any listener sees them, so a core is never asked to build snapshots faster than that.
`HELLO` is not limited: one per connection, fixed cost.

**Lifecycle.** On join the client sends `HELLO`; the core answers `HELLO_ACK` and pushes every
active board, roster included. On disconnect the client clears all state. Respawns and dimension changes clear
**nothing** — the HUD survives them and needs no resend.

**Throttle on view change, not on tick.** The core emits a snapshot only when it differs from
the last one it sent, capped around 5 Hz. A team moving from rank 30 to 29 changes nothing
visible and produces no packet, which leaves traffic near zero outside the hot moments of an
event.

**Smoothness is the client's job.** Rows moving up and down are interpolated locally between
snapshots. Never raise the packet rate to make the board look fluid.

**Detecting the mod.** On Paper, `getListeningPluginChannels()` says whether a player has Tally
installed. If they don't, the core simply sends them nothing and nothing breaks — which matters,
because at any real event some players won't have it.
