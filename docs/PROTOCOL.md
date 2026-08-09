# Tally wire protocol — v1

Tally holds no event logic. It is **transport and rendering**: an external core — a Fabric mod
or a Paper plugin — owns the data and pushes it to the client, which draws it.

Paper and Fabric servers emit **byte-identical packets** on the same channel, so there is a
single client implementation that neither knows nor cares which platform spoke to it.

---

## Transport

**Channel:** `tally:v1`

The version lives in the channel name. When the format changes, `v2` runs alongside `v1`
instead of stranding older clients in the middle of a season.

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

**Lifecycle.** On join the client sends `HELLO`; the core answers `HELLO_ACK` and pushes every
active board. On disconnect the client clears all state. Respawns and dimension changes clear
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
