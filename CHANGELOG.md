# Changelog

All notable changes to Create: Stock Keeper Plus. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [0.7.1] - 2026-12-16

### Fixed
- JEI-style search now finds the same items as JEI's search bar:
  - `@mod` also matches the extra mod names other mods register with JEI. For example, `@aero` now finds
    Create Simulated and Create Offroad items too, as it does in JEI.
  - Mod names are matched without spaces (`@createaero`), against the mod that shows the item as well as
    the one that registered it, and with JEI's short names when JEI's `searchShortModNames` is on.
  - Extra item names registered with JEI are searched (JEI's `searchIngredientAliases`).
  - Tooltip search matches whole tooltip words the way JEI does, including the words of the name line.
  - `#tag` matches the tag's path without its namespace, as JEI does (`#ingots` finds `c:ingots/iron`,
    `#c:ingots` finds nothing). For block items it also matches the block's tags, when JEI's
    `lookupBlockTagsEnabled` is on.
  - `%tab` only matches tabs that are shown, and matches their names word by word.
  - A prefix on its own (`-@`, `#`) is ignored, as in JEI: before, `-@` hid every item.

## [0.7.0] - 2026-12-13

### Added
- Live stock in JEI recipes: the stock keeps updating while a JEI recipe is open from the Stock Keeper, so
  JEI's `+` button turns on as soon as the missing ingredients arrive, without closing and reopening the recipe.

## [0.6.0] - 2026-12-08

### Added
- A mod icon, shown in the Mods list.

### Changed
- The mod is now called **Create: Stock Keeper Plus** (in the Mods list, controls and config screen). Its id,
  jar name, config file and saved data are unchanged.
- Saved data (orders, searches, destinations, favorites, groups, remembered gauges and containers) moved from
  `config/stockkeeperplus/` to a `stockkeeperplus/` folder in the game directory, so modpacks that ship
  `config/` no longer carry it. Existing data is moved on the first start.
- The Mods list shows the author, a link to the project page and to the issue tracker; JEI and
  Create: Remote Terminal are declared as optional dependencies.

## [0.5.0] - 2026-12-03

### Added
- Recent crafts appear as soon as the craft is sent, faded until the crafted items reach the stock.
- Sending an order clears the search, so the next opening starts from the whole list instead of the search
  used for that order (configurable).

### Changed
- Clicking the search box (or `Ctrl` + `F`) on the Factory Gauges or Storage tab goes back to the Stock tab.

## [0.4.0] - 2026-11-29

### Added
- The search works like JEI's: every word must match in any order (`mech a` finds Mechanical Arm), with `|`,
  `-word`, quotes and the `@ # $ % &` prefixes, following JEI's own search settings. Configurable.
- Recent crafts: items sent to be crafted from the Stock Keeper (JEI's recipe row) get a category at the top of
  the list, above Favorites, whatever the search (configurable). They stay for 5 minutes (configurable, 0 turns
  it off) or until they are ordered. Requests sent by Factory Gauges are not listed.
- Destinations: the address label is split into three sections with the addresses each Stock Ticker sends to
  most; clicking one sends the order there. A small arrow lists every saved destination and the loaded
  Frogports and Postboxes, with a pencil row to type an address by hand. Create's address menu lists the same
  destinations. All configurable.

## [0.3.0] - 2026-11-28

### Added
- The search text is kept when the screen closes, separately for every Stock Ticker, like the order.
- Config options (Mods list > Stock Keeper Plus > Config, or `config/stockkeeperplus-client.toml`):
  remember the order, remember the search, favorites, exact counts in tooltips, numpad Enter, the Factory Gauges
  and Storage tabs, the storage bar and the gauge map animations.
- The config screen is translated, and the sort order shows its name instead of its internal id.

### Changed
- `Esc` no longer clears the search first: it closes the screen right away, as in Create.
- Storage tab: each row shows the container name on its own line, with the fill bar and slot count below it,
  so long names are no longer cut short.

### Fixed
- An Item Vault that was only partly loaded when first read could be counted with fewer slots than it has,
  so the storage bar and the totals jumped around and could pass 100%.
- The storage bar under the order now uses the server's data on every tab, like the Storage tab, instead of
  only what the client has loaded.
- The Factory Gauges and Storage tabs no longer draw the item grid under their cover, so item decorations
  from other mods (such as Relics' upgrade icons) no longer show through.

## [0.2.0] - 2026-11-27

First public release, for Minecraft 1.21.1, NeoForge 21.1.219+ and Create 6.0.10.

### Added
- Sorting button next to the search bar: quantity high to low, low to high, name, mod then name.
- Favorites (`Alt` + click) with their own category at the top and a star on the slot.
- The order is saved when the screen closes, per Stock Ticker.
- Exact counts in item tooltips, with stacks written as on Create's clipboards.
- Collapse all / expand all categories.
- Factory Gauges tab: 2D map of the network's gauges with Create's arrows and request animations.
- Storage tab: one row per container or named group, fill levels, contents on hover (server side needed).
- Storage fill bar under the order slots.
- Keys: `Ctrl+F` search, `Esc` clears the search, `Ctrl+Delete` clears the order, numpad `Enter` sends it.
- JEI recipe row usable on every tab.
- Optional server part: container contents and gauges or containers outside the client's loaded chunks.
- English and Italian translations.

[Unreleased]: https://github.com/CrashBugITA/stock-keeper-plus/compare/v0.7.1...HEAD
[0.7.1]: https://github.com/CrashBugITA/stock-keeper-plus/compare/v0.7.0...v0.7.1
[0.7.0]: https://github.com/CrashBugITA/stock-keeper-plus/compare/v0.6.0...v0.7.0
[0.6.0]: https://github.com/CrashBugITA/stock-keeper-plus/compare/v0.5.0...v0.6.0
[0.5.0]: https://github.com/CrashBugITA/stock-keeper-plus/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/CrashBugITA/stock-keeper-plus/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/CrashBugITA/stock-keeper-plus/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/CrashBugITA/stock-keeper-plus/releases/tag/v0.2.0
