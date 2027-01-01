# Pox Mods

Client-side Minecraft mods by Poxeon.

**Currently:** Minecraft 1.21.1 on Fabric. **Planned:** more Minecraft versions and other mod loaders.

## What makes them different
- **Client-side only:** they run on any server, including public ones. The server needs nothing.
- **Standalone:** every mod is a single jar. On Fabric, the only thing it needs is Fabric API.
  There is no shared core library to install or keep up to date.
- **Better together:** some mods know each other. With both installed, they work together on their own.
  With only one, it works just as well alone.
- **Modpack-friendly:** built to work next to other mods without hooking into more than they need.
- **One look:** all mods share the same UI style. Every mod has a settings screen where optional parts,
  tooltips and sounds can be switched off.

## Installing (Fabric 1.21.1)
1. Install [Fabric Loader](https://fabricmc.net/use/) for 1.21.1 and [Fabric API](https://modrinth.com/mod/fabric-api).
2. Download the jars you want from the [Releases](../../releases) page.
3. Put them into your `mods` folder.

The file name of each jar says which Minecraft version and loader it is for.

## Opening the mods
- Every mod has its own keys (Options → Controls → Key Binds). Keys that are not set at first can be set there.
- With [Mod Menu](https://modrinth.com/mod/modmenu) installed, each mod's settings open from its button there.
- **PoxHud** is the HUD editor of all Pox mods: with it installed, the HUD parts of the other mods can be moved,
  resized and switched off row by row ("Move HUD"). Without it they stay where each mod puts them.

## Mods
| Mod | What it does | Also needs |
|-----|--------------|------------|
| PoxChat | Chat tabs, highlights, a searchable history and notifications. | - |
| PoxInventory | Remembers what is in your chests, finds items, sorts and locks slots. | - |
| PoxJournal | An old leather journal that writes down your adventures by itself. | - |
| PoxMap | Minimap and world map with waypoints, drawn as an old parchment scroll. | - |
| PoxShapes | Building helper: circles, spheres, domes, blueprints and paths as a ghost outline, plus project lists. Parts snap together, blueprints turn by 45 degrees and play as a time-lapse. Paths, walls and rivers can split off; paths wind up mountains by themselves and cross gaps on 13 kinds of bridges; big blueprints can be built in parts. In Creative also as real blocks, with area tools and a terrain brush. | - |
| PoxPrinter | Prints PoxShapes plans: the missing blocks around you are put down by themselves, turned the right way. | PoxShapes |
| PoxMon | Helpers for Cobblemon: team planner, damage calculator and hints. | Cobblemon (optional) |
| PoxHud | Move and resize every HUD part, plus a to-do list (also places the HUD parts of the other Pox mods). | - |
| PoxBattle | Battle simulator, team builder and Pokedex for Cobblemon, made for the Cobblemon Delta server. | Cobblemon |
| PoxKeyAtlas | All your key bindings on a drawn keyboard and mouse: see conflicts, rebind on the spot, keystrokes HUD. | - |
| PoxHub | One place for all your Pox mods: open them and their settings, see and download updates. | - |

## Data
`data/poxbattle/` holds the ranked usage of the current Cobblemon Delta season (`usage-<rating>.json`), which PoxBattle
downloads. The numbers come from the Cobblemon Delta server and belong to it; the licence covers the file format and
the code only.
`data/poxbattle/delta/` holds PoxBattle's Delta data files, built from the source of
[Delta Showdown](https://github.com/deadslayer9000/pokemon-showdown) (MIT licence, see `LICENSE-delta-showdown` there).

## Feedback
Found a bug or have an idea? Open an [issue](../../issues).

## License
[MIT](LICENSE.md)
