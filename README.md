# Create: Stock Keeper Plus

Quality-of-life improvements for **Create**'s Stock Keeper screen: a search that works like JEI's, sorting,
favorites, recent crafts, one-click destinations, a saved order and search, exact counts, keyboard shortcuts,
a map of the network's Factory Gauges and an overview of its storage.

**Create: Remote Terminal** opens the same screen, so everything below works there too.

| | |
|---|---|
| Minecraft | 1.21.1 |
| Loader | NeoForge 21.1.219 or newer |
| Requires | Create 6.0.10 (6.0.x) |
| Works with | Create: Remote Terminal, JEI |
| Side | Client; optional on the server |
| Languages | English, Italian |

## Download

Get the jar from the [Releases](../../releases) page and put it in the `mods` folder. What changed in each version is in the [changelog](CHANGELOG.md).

- **Client only:** everything works except reading what is inside containers. Gauges and containers are read
  from what your client has loaded and remembered between visits.
- **Client and server** (single player counts as both): also shows the contents of each container on hover,
  and the gauges and containers the server has loaded, even far away from you.

The mod is optional on both sides: a client with it can join a server without it, and the other way round.

## Features

### Stock tab

![Recent crafts, favorites and the collapse / expand buttons](docs/screenshots/4-recent-crafts-favorites.png)

- **Sorting** – a button next to the search bar cycles the order of the items in each category:
  quantity high to low, quantity low to high, name, mod then name. Right click goes back.
- **Search like JEI** – the search box understands JEI's syntax: every word must match, in any order
  (`mech a` finds Mechanical Arm), `|` for alternatives, `-word` to exclude, `"quotes"` for a phrase,
  `@` mod, `#` tag, `$` tooltip, `%` creative tab, `&` item id. It follows JEI's own search settings
  (which prefixes are needed, searched without prefix or off).
  Clicking the search box from another tab goes back to the Stock tab.
- **Favorites** – `Alt` + click an item to pin it. Favorites get their own category at the top of the list
  and a small star on their slot.
- **Recent crafts** – items you send to be crafted with JEI's recipe row get their own category at the top,
  above Favorites, for a few minutes (5 by default), so you can see when they are ready without searching for
  them again. They appear as soon as the craft is sent, faded until the first crafted items reach the stock. By default they show whatever the search. An item leaves the category as soon as you order it
  (to take it, or as an ingredient of the next craft). Requests sent by Factory Gauges are not listed.
- **Live stock in JEI recipes** – the stock keeps updating while a JEI recipe is open from the Stock Keeper, so
  the `+` button turns on as soon as the missing ingredients arrive. No need to close and reopen the recipe
  while something is still being crafted.
- **Saved order** – the items in the order (cart) are kept when you close the screen, separately for every
  Stock Ticker. They are still there next time you open it.
- **Saved search** – the search text is kept too, so the list opens filtered the way you left it. Sending
  an order clears it, so after a craft or a pickup the next opening starts from the whole list.
- **Exact counts** – item tooltips show the exact amount in stock and in the order, with stacks the way
  Create writes them on clipboards: `12,345 | 192▤ +57`.
- **Collapse / expand all** – two buttons close or open every category at once.

### Destinations

![The address label split into the three most used destinations](docs/screenshots/2-destinations.png)

The address label is split into three sections, like tickets along tear lines, holding the addresses this
Stock Ticker sends to most (counted from the orders you send yourself, so automated requests do not count).

- **Click a section** to send the order there right away; with an empty order it only selects it. The
  current destination looks pressed.
- **The small arrow** on the right lists every saved destination, most used first, then the Frogports and
  Postboxes your client has loaded. Scroll it with the wheel, close it with `Esc` or a click elsewhere.
- **The pencil**, last row of the list, brings back Create's text box to type an address by hand. Its menu
  lists the same destinations. An address typed by hand takes the third section while it is selected.
- Until you have sent anything, Create's text box is shown as usual.

Every part can be turned off per player, down to Create's plain text box.

![The list of saved destinations with the pencil row](docs/screenshots/3-destination-list.png)

### Factory Gauges tab

![Map of the Factory Gauges with Create's arrows](docs/screenshots/5-factory-gauges.png)

A 2D view of the Factory Gauge walls connected to the network, drawn like the real gauges:

- gauges with their item, the amount in storage and the target (`1/2 stacks`);
- Create's arrows between gauges, following the same routes as in the world;
- the status color and bulb of each gauge, a flash when a gauge sends a request, and moving arrows while it
  is waiting for ingredients;
- drag to move, mouse wheel to zoom; zooming out goes as far as needed to see every gauge;
- tooltips with amounts, target, incoming items, recipe address and ingredients.

Gauges that are not loaded keep the values from the last time they were seen.

### Storage tab

![Storage tab with network fill, containers and groups](docs/screenshots/1-storage-tab.png)

- One row per container on the network (Item Vaults, chests, barrels, any modded inventory behind a Stock
  Link), with its size and how full it is.
- **Groups** – the tag button on a row puts the container in a named group. Containers in the same group
  are shown as one row. Rename a group from the same button; an empty name dissolves it.
- **Contents** – hovering a row shows what is inside as item icons with amounts (needs the mod on the
  server).
- A totals header: slots used, items stored and different items.

A thin bar under the order slots shows how full the network's storage is, on every tab.

### Keys

| Key | Action |
|---|---|
| `Ctrl` + `F` | Focus the search box |
| `Ctrl` + `Delete` | Clear the order |
| Numpad `Enter` | Send the order (same as Create's `Shift` + `Enter`) |
| `Alt` + click | Add or remove a favorite |
| `Esc` | Close the destination list (otherwise the screen, as in Create) |

`Ctrl+F` and `Ctrl+Delete` can be changed in Minecraft's Controls menu.

### JEI

The recipe row that JEI's `+` button adds above the order works on every tab.

## Configuration

Every player picks their own settings: they live on the client, so a server cannot change them. Open them from
the Mods list (**Create: Stock Keeper Plus → Config → Client settings**) or edit
`config/stockkeeperplus-client.toml`. Changes apply right away; the destination options the next time the
screen opens.

The screen has three groups. Each row gives the name on the screen, the key in the file and the default.

### Stock Keeper

| Option | Key | Default | What it does |
|---|---|---|---|
| Sort order | `sortMode` | Quantity, high to low | Order of the items in each category; the sort button changes it too |
| Remember the order | `rememberOrder` | On | Keep the order when the screen closes, per Stock Ticker |
| Remember the search | `rememberSearch` | On | Keep the search text when the screen closes, per Stock Ticker |
| Clear the search on send | `clearSearchOnSend` | On | Sending an order clears the search |
| JEI-style search | `jeiSearch` | On | Search with JEI's syntax and settings; off, Create's search (the whole text as one string) |
| Favorites | `favorites` | On | `Alt` + click favorites and the Favorites category |
| Recent crafts (minutes) | `recentCraftsMinutes` | 5 (0–120) | How long sent crafts stay in the Recent crafts category; 0 turns it off |
| Recent crafts ignore the search | `recentCraftsIgnoreSearch` | On | Show recent crafts whatever the search; off, only those that match it |
| Exact counts | `countTooltip` | On | Amounts in stock and in the order in item tooltips |
| Numpad Enter sends | `numpadEnterSends` | On | Numpad `Enter` sends the order, like `Shift` + `Enter` |
| Destination buttons | `destinationButtons` | On | The three destination sections and the list, in place of the address box |
| Destinations in the address menu | `destinationMenu` | On | Most used addresses and loaded Frogports / Postboxes in Create's address menu |
| Picking a destination sends | `pickDestinationSends` | On | Clicking a destination (a section, the list or the address menu) sends the order |

### Tabs

| Option | Key | Default | What it does |
|---|---|---|---|
| Factory Gauges tab | `gaugesTab` | On | Show the gauge map tab |
| Storage tab | `storageTab` | On | Show the containers tab |
| Storage bar | `storageBar` | On | Show the fill bar under the order slots |

### Factory Gauges

| Option | Key | Default | What it does |
|---|---|---|---|
| Animations | `animations` | On | Request flashes and moving arrows on the gauge map |

### Saved data

Saved orders, searches, destination counts, favorites, groups and the remembered gauges and containers are
stored per world in the `stockkeeperplus/` folder of the game directory (next to `mods/` and `config/`), so
modpacks that ship `config/` do not carry them. Versions up to 0.5.0 kept them in `config/stockkeeperplus/`;
they are moved there on the first start. Recent crafts are kept in memory only.

## Building

See [stockkeeperplus/README.md](stockkeeperplus/README.md).

```
cd stockkeeperplus
./gradlew build
```

The jar ends up in `stockkeeperplus/build/libs/`.

## Translations

The mod speaks English and Italian. Translations are welcome: copy
[`en_us.json`](stockkeeperplus/src/main/resources/assets/stockkeeperplus/lang/en_us.json) to your language's code
(for example `de_de.json`), translate the values and open a pull request. Use Create's own terms for its blocks
and items, as the Italian file does.

## Bugs and ideas

Open an [issue](../../issues/new/choose). For a bug, say which versions of the mod, Create and NeoForge you use
and attach the log (`logs/latest.log`, through [mclo.gs](https://mclo.gs)).

## License

MIT, see [LICENSE](LICENSE). Parts of the code follow Create's own code (MIT, Copyright simibubi and
contributors). Create, Create: Remote Terminal and JEI belong to their authors.
