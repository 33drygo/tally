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
  "scale": 1.0,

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

  "icon":    { "x": 3, "y": 2, "size": 16, "shadow": true },
  "members": { "size": 8, "gap": 1, "max": 4, "align": "left", "shadow": true },

  "rank":  { "x": 24, "y": 6, "align": "right", "format": "%s.", "color": "#FFFFFF", "shadow": true },
  "name":  { "x": 30, "y": 6, "align": "left",  "max_width": 90,
             "overflow": "ellipsis", "color": "#FFFFFF", "shadow": true },
  "score": { "x": -4, "y": 6, "align": "right", "format": "%s pts", "color": "#FFD700", "shadow": true },

  "overrides": [
    { "when": { "eliminated": true }, "name": { "color": "#FF5555" } },
    { "when": { "self": true },       "name": { "color": "#00FF88" } },

    { "when": { "entry": "red" }, "row": "myevent:tally/elytra/row_red.png" },
    { "when": { "entry": "red", "eliminated": true },
      "row": "myevent:tally/elytra/row_red_out.png" }
  ]
}
```

### Fields

| field | meaning |
|---|---|
| `row_height` | rendered height of a row, in screen pixels. Drives the whole board's scale. |
| `row_gap` | vertical space between rows. |
| `scale` | multiplies the finished board — rows, header and gaps alike. `0.1` to `10`, defaults to `1.0`. |
| `header.height` | rendered height of the header; its width follows its own aspect ratio. |
| `header.gap` | space between the header and the first row. |
| `header.align` | `left` · `center` · `right`. Only does anything when the header's width differs from the rows'. With matching widths — the normal case — it is a no-op. Defaults to `center`. |
| `rows.*` | the four row textures. |
| `icon` | position, size and drop shadow of the team icon or player head. |
| `members` | a row of member heads drawn in place of the icon. Leave it out to ignore rosters entirely. |
| `rank`, `name`, `score` | text slots. |
| `overrides` | conditional restyling rules. |

### Icon shadow

`"shadow": true` paints the icon a second time, one pixel **straight down**, multiplied to a black
silhouette at just over half alpha. Whatever shape the artwork has becomes its own shadow, so a
transparent team logo casts its outline rather than a box. Defaults to `false`, so themes written
before this look unchanged.

Straight down rather than the diagonal vanilla uses for text: in a column of stacked icons a
diagonal offset reads as the artwork sitting off-centre instead of as a shadow.

The offset is a source-texture pixel, like every other coordinate, so it scales with the board
instead of thinning out as the rows grow.

### Slot properties

- `x`, `y` — relative to the row's top-left corner. A **negative `x` measures from the right
  edge**, which is what you want for a right-aligned score that should stay pinned as the board
  scales.
- `align` — `left` · `center` · `right`, relative to the anchor point.
- `max_width` — available width before `overflow` kicks in.
- `overflow` — `ellipsis` (truncate with `...`) or `scale` (shrink the text to fit).
- `format` — wraps the value, with `%s` standing for it. Defaults to `"%s"`, the value alone.
- `color` — `#RRGGBB`, or `#AARRGGBB` to control alpha.
- `shadow` — vanilla text drop shadow.

### Formatting a value

`format` is where an ordinal marker, a unit or a separator belongs:

| slot | `format` | drawn |
|---|---|---|
| `rank` | `"%s."` | `4.` |
| `rank` | `"#%s"` | `#4` |
| `score` | `"%s pts"` | `1200 pts` |

Substitution is literal, not `String.format` — anything other than `%s` is drawn as written, and
a malformed format cannot throw mid-render. The value is substituted once and not rescanned.

It applies before `max_width` is measured, so a long suffix counts against the space the slot
has. It does not apply to a slot with nothing to draw: an empty value stays empty rather than
leaving a bare suffix behind.

The bundled `tally:default` sets `"format": "%s°."` on its rank slot. That marker used to be
hard-coded in the renderer, where no board could opt out of it; themes that say nothing now get
the bare number.

### Player heads

A `PLAYER_HEAD` icon is drawn from the skin the client already has, and the last skin seen for
each player is remembered for the session. **A player who disconnects keeps their head**, because
the board keeps their row.

The one case left without an icon is a player this client has **never seen online** — someone who
entered the ranking while already offline. A core that ranks people who may never appear should
send those rows a `TEXTURE` icon instead.

### Texture fallbacks

`eliminated` falls back to `normal`, and `self_eliminated` falls back to `self`. A board that
never eliminates anyone only has to ship two row textures, and the elimination art is never
loaded if it is never used.

---

## Member heads

A board that ranks **teams** can draw the team's members as a row of heads where its logo would
otherwise sit. The heads come from the core's `BOARD_ROSTER`; the theme decides whether to use
them. Two boards of one event can disagree, because this is a theme's choice and not the core's.

```json
"icon":    { "x": 3, "y": 2, "size": 16 },
"members": { "size": 8, "gap": 1, "max": 4, "align": "left", "shadow": true }
```

| field | meaning |
|---|---|
| `size` | side of one head, in source pixels. Defaults to `8`. |
| `gap` | space between heads. Defaults to `1`. |
| `max` | how many **places** the row has. Every one is drawn, so the row is the same width on every entry. Defaults to `4`. |
| `fallback` | texture for a place with no head in it. Left out, the place stays empty. |
| `align` | `left` · `center` · `right`, relative to the anchor. Defaults to `left`. |
| `x`, `y` | **default to the icon slot's**, so the heads land exactly where the logo was. |
| `shadow` | same drop shadow as the icon. Defaults to `false`. |
| `hides_name` | drop the `name` slot on rows that drew heads. Defaults to `false`. |

**Leaving the block out is the off switch.** A theme with no `members` ignores rosters entirely,
which is why every theme written before this one is unaffected.

Heads **replace** the icon on rows that have members. Rows that do not — a solo player among
teams, or any row at all before the roster arrives — draw their own icon as usual, so a board is
never left with a hole in its icon column. Give `members` its own `x`/`y` if you want the logo
*and* the heads.

`hides_name` is for the layout where a row is **rank, then heads or icon, then score**: the faces
already say who the entry is, so the name beside them is noise. It applies **only to the rows that
actually drew heads** — a row that fell back to its icon keeps its name, which by then is the only
thing identifying it.

Size is fixed, never shrunk to fit: a team of seven draws `max` heads and stops. Heads that
changed size with the team would stop lining up down the board, which is most of what makes the
column readable.

### Empty places

`max` is a count of places rather than a ceiling — **all of them are drawn**, so the row is the
same width whether the entry has two members or six, and whatever sits beside it never shifts.

A place ends up with no head in it for two reasons, and both take `fallback`:

- the team is **shorter** than `max`;
- the member's skin is one this client has **never seen online**. A roster names a whole team,
  including people who were already offline when you joined, so this is far more common than it
  is for a single `PLAYER_HEAD` icon. There is no fix from the client side: a skin that has never
  been in your tab list is not in memory.

```json
"members": { "size": 12, "max": 4, "fallback": "myevent:tally/unknown_head.png" }
```

Without `fallback` the place is simply left empty, which is what themes did before this existed —
so adding the field is the only thing that changes anything.

An entry with **nobody at all** in the roster is not a short team, it is a row with no team: a
solo player among teams, or any row before the roster arrives. Those keep their icon and their
name instead of drawing a row of placeholders.

---

## Overrides

`overrides` is a list of rules. Each has a `when`, and every row it matches gets restyled.

```json
"overrides": [
  { "when": { "eliminated": true }, "row": "myevent:tally/row_out.png" },
  { "when": { "entry": "red" },     "row": "myevent:tally/row_red.png",
                                    "icon": "myevent:tally/logo_red.png" },
  { "when": { "entry": "red", "eliminated": true },
    "row": "myevent:tally/row_red_out.png", "name": { "color": "#FF9090" } }
]
```

### Conditions

| condition | matches |
|---|---|
| `entry` | the row whose `entryId` is this — a team key or a player UUID |
| `eliminated` | `true` for rows in the elimination zone, `false` for the rest |
| `self` | `true` for the viewer's own row |

All three are optional and the ones present must **all** hold. `{}` matches every row.

`eliminated` and `self` rather than the four row states: *"red, when eliminated"* is one rule
this way, and two the other way, since it has to hold whether or not the viewer is on red.

### What a rule can set

| key | effect |
|---|---|
| `row` | the row texture, replacing whatever `rows` resolved to |
| `icon` | an icon texture, **overriding the one the core sent** for that row |
| `rank`, `name`, `score` | `color` and `shadow`, applied on top of the slot |

A rule sets **only what it names**; everything else falls through. Slots still carry `color` and
`shadow` only — moving text per state or per team would let a board's own rows disagree about
where their columns are.

`row` is a single texture, not the four-way block: a rule can already say which state it applies
to, so spelling out four again would be two ways of saying the same thing that could disagree.

### Which rule wins

**More conditions wins.** `{"entry": "red", "eliminated": true}` beats `{"eliminated": true}`,
which beats `{}`. Between rules with the *same* number of conditions, the one written later in
the file wins.

Nothing to number, and it makes the common pair fall out on its own:

```json
{ "when": { "eliminated": true }, "row": "row_out.png" },
{ "when": { "entry": "red", "eliminated": true }, "row": "row_red_out.png" }
```

Red gets its own elimination art; every other team gets the shared one. Delete the second rule
and red falls back to `row_out.png` like everyone else — that is the whole switch between "custom
per team" and "one for all".

One thing to watch: `{"entry": "red"}` and `{"eliminated": true}` have **one condition each**, so
for a red row that is eliminated the tie is broken by file order. Put the general rule first, or
say what you mean with `{"entry": "red", "eliminated": false}`.

### The older shape still works

`overrides` also accepts the map keyed by row state that themes used before rules existed:

```json
"overrides": { "eliminated": { "name": { "color": "#FF5555" } } }
```

It is translated into rules internally, so there is one engine underneath and no behaviour to
learn twice. Use the list for anything new — the map cannot express a condition on an entry.

### Omitting things

Any of `icon`, `rank`, `name` and `score` can be left out entirely and simply is not drawn — so
a theme whose art already bakes in the position number just omits `rank`. An `icon` with
`"size": 0` is likewise skipped.

---

## Not part of the theme

**Where the board sits on screen is not the theme's business**, and a core should not be able to
move someone's HUD around either.

It currently sits at the **right edge, vertically centred**: the vanilla scoreboard sidebar's
spot, which is where players already look for this information, and which Tally is replacing
rather than competing with. Anchor, `x`/`y` offset and a player-side scale exist in the code as
fixed values — there is **no config screen and no config file yet**, so today they cannot be
changed without recompiling.

How big the board is *does* belong to the theme, which is what `scale` is for. The player's own
scale, once it is reachable, multiplies it rather than replacing it: a designer doubling their
board must not undo someone's accessibility setting.
