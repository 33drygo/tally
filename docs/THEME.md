# Tally themes

A theme is what a board looks like: five textures and the coordinates of the four things drawn
on top of them.

Themes live in the **server's resource pack**, under the **event's** namespace — not under
`tally`. The core only ever sends a `themeId`; textures never cross the wire. That is what lets
one client mod serve every event, each with its own art, and lets a designer restyle a board by
editing the pack without touching the plugin or asking anyone to update a jar.

---

## Resolving a theme id

`themeId` is a plain identifier, `namespace:name`, and resolves to:

```
assets/<namespace>/tally/themes/<name>.json
```

So `myevent:elytra_race` → `assets/myevent/tally/themes/elytra_race.json`.

**Texture paths inside a theme are relative to `textures/`**, the same as everywhere else in
Minecraft: `myevent:tally/elytra/row.png` is the file
`assets/myevent/textures/tally/elytra/row.png`. Team icon identifiers sent over the wire by the
core follow the exact same rule.

Tally ships a **default theme**, `tally:default`, used when a player declines the resource pack
or when a theme fails to load, so a missing file degrades into something readable instead of a
purple-and-black board. Its art is deliberately plain placeholder bars — events ship their own.

A theme that fails to parse is **cached as failed**. Without that, a broken file would be
re-read and re-logged every frame. Fix the theme and press F3+T; the reload drops the cache.

---

## Coordinates and scale

Coordinates are expressed in **source texture pixels**, not screen pixels.

```
scale     = row_height / <real pixel height of the row texture>
row width = <real pixel width of the row texture> × scale
```

The designer works in the PNG's own coordinate space, and the whole board scales together
without ever distorting. Row height is fixed by the theme; row width follows from the texture's
aspect ratio, which is why long names need `max_width` and an `overflow` policy rather than a
wider box.

The four row textures **must share the same dimensions**. The header has its own aspect ratio
and its own height.

---

## Schema

```json
{
  "row_height": 20,
  "row_gap": 1,

  "header": {
    "texture": "myevent:tally/elytra/header.png",
    "height": 26,
    "align": "center",
    "gap": 2
  },

  "rows": {
    "normal":          "myevent:tally/elytra/row.png",
    "eliminated":      "myevent:tally/elytra/row_eliminated.png",
    "self":            "myevent:tally/elytra/row_self.png",
    "self_eliminated": "myevent:tally/elytra/row_self_eliminated.png"
  },

  "icon":  { "x": 3,  "y": 2, "size": 16 },
  "rank":  { "x": 24, "y": 6, "align": "right", "color": "#FFFFFF", "shadow": true },
  "name":  { "x": 30, "y": 6, "align": "left",  "max_width": 90,
             "overflow": "ellipsis", "color": "#FFFFFF", "shadow": true },
  "score": { "x": -4, "y": 6, "align": "right", "color": "#FFD700", "shadow": true },

  "overrides": {
    "eliminated":      { "name": { "color": "#FF5555" } },
    "self":            { "name": { "color": "#00FF88" } },
    "self_eliminated": { "name": { "color": "#FF8888" } }
  }
}
```

### Fields

| field | meaning |
|---|---|
| `row_height` | rendered height of a row, in screen pixels. Drives the whole board's scale. |
| `row_gap` | vertical space between rows. |
| `header.height` | rendered height of the header; its width follows its own aspect ratio. |
| `header.gap` | space between the header and the first row. |
| `header.align` | `left` · `center` · `right`. Only does anything when the header's width differs from the rows'. With matching widths — the normal case — it is a no-op. Defaults to `center`. |
| `rows.*` | the four row textures. |
| `icon` | position and size of the team icon or player head. |
| `rank`, `name`, `score` | text slots. |
| `overrides` | per-state tweaks, applied on top of the base slots. |

### Slot properties

- `x`, `y` — relative to the row's top-left corner. A **negative `x` measures from the right
  edge**, which is what you want for a right-aligned score that should stay pinned as the board
  scales.
- `align` — `left` · `center` · `right`, relative to the anchor point.
- `max_width` — available width before `overflow` kicks in.
- `overflow` — `ellipsis` (truncate with `…`) or `scale` (shrink the text to fit).
- `color` — `#RRGGBB`, or `#AARRGGBB` to control alpha.
- `shadow` — vanilla text drop shadow.

### Player heads

A `PLAYER_HEAD` icon is drawn from the skin the client already has cached, which means the
player has to be **in the viewer's tab list**. A core that ranks entries for people who may be
offline should send those rows a `TEXTURE` icon instead — otherwise the row simply draws
without one.

### Texture fallbacks

`eliminated` falls back to `normal`, and `self_eliminated` falls back to `self`. A board that
never eliminates anyone only has to ship two row textures, and the elimination art is never
loaded if it is never used.

### Overrides

An override reapplies **only the properties it names**, leaving the rest of the slot intact. The
three keys are `eliminated`, `self` and `self_eliminated`, matching the row states in
[PROTOCOL.md](PROTOCOL.md).

Overrides carry **`color` and `shadow` only**. Moving text around per state would let a board's
own rows disagree about where their columns are, which is never what a designer wants.

### Omitting things

Any of `icon`, `rank`, `name` and `score` can be left out entirely and simply is not drawn — so
a theme whose art already bakes in the position number just omits `rank`. An `icon` with
`"size": 0` is likewise skipped.

---

## Not part of the theme

**Where the board sits on screen is client configuration**, owned by the player rather than the
event — a core should not be able to move someone's HUD around.

The default is the **right edge, vertically centred**: the vanilla scoreboard sidebar's spot,
which is where players already look for this information, and which Tally is replacing rather
than competing with. Configurable via anchor, `x`/`y` offset and scale.
