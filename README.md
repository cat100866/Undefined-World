# Undefined World

A Fabric mod that generates one chunk of terrain from any seed and puts it where you're standing.

You give it a seed, a world type, and maybe a biome. It runs vanilla's chunk generator in memory with those settings, then copies the blocks into your world. Caves, ore, trees and structures come along with the terrain, because it's the same code path the game uses.

No new dimension, no map exporter. It moves a piece of one world into another.

## Why

Comparing two seeds normally means two save files and a lot of loading screens. Putting a mountain from seed A into the world you're actually building in normally means WorldEdit and a free afternoon.

Here it's one command:

```
/undefchunk 12345
```

Stand where you want the chunk, run it, and the 16×16 under your feet becomes what seed 12345 would have produced there. Run it somewhere else and you get another piece. Nothing about the rest of your world changes.

## Requirements

| Minecraft | Mod version | Fabric Loader | Fabric API | Java |
|---|---|---|---|---|
| 26.4.1 | 3.0.0-mc26.4-r1 | 0.20.1+ | 0.170.0+26.4.1 | 25 |
| 26.1.2 | 2.0.0-mc26.1-r1 | 0.19.5+ | 0.155.3+26.1.2 | 25 |
| 1.21.10 | 1.0.0-r21 | 0.19.5+ | 0.138.4+1.21.10 | 21 |

The mod works server-side. Install it on the client too if you want the in-game panel and the save converter.

## Commands

Everything lives under `/undefchunk` and `/undef`. Both need gamemaster permission (cheats on in singleplayer, or op).

| Command | What it does |
|---|---|
| `/undefchunk` | Use the save's real seed, overworld, automatic biome |
| `/undefchunk <seed>` | Seed can be a number or a string |
| `/undefchunk <seed> <world>` | `overworld`, `amplified`, `flat`, `floating`, `caves` |
| `/undefchunk <seed> <world> auto` | Let the seed decide the biome |
| `/undefchunk <seed> <world> <biome>` | e.g. `minecraft:pale_garden` |
| `/undefchunk <seed> <world> <biome> lite` | Terrain and caves only, skip decoration |
| `/undefchunk structure [small\|all]` | Add structures to terrain that's already there |
| `/undefchunk regen [vegetal\|ores\|lakes]` | Re-roll one category in place |
| `/undef status` | Gravity, mob spawning, flight |
| `/undef gravity <0..1>` | 0 is zero-g |
| `/undef spawn <true\|false>` | Turn natural spawning on or off |
| `/undef fly <on\|off>` | Survival flight |
| `/undef unlock` | Allow chunk generation in normal worlds |
| `/undef lock` | Put it back under lock |

Outside an Undefined world the whole thing is locked: the command, the panel and the hotkey all answer with the same line telling you to run `/undef unlock`. The flag sits in `undefined_world.json` next to `level.dat`, so it survives a restart. Unlocking needs real cheats, not just being the owner of a singleplayer save, which is what keeps it from happening by accident in a survival world.

Command blocks and the console work too. They generate around the command source's position and write progress into the command output.

Range is 1×1, 3×3 or 9×9 chunks, set in the panel rather than the command. 9×9 takes a while.

## The panel

Press `L` in game. It gives you a seed field and four pickers: world type, biome, range, and how much to generate. The pickers are paged lists instead of scrolling ones, two columns a page, because scrolling a long list on a phone or with a controller is miserable.

The biome list is read from the registry at runtime, so modded biomes show up without any configuration.

## Undefined world type

There's a world type called Undefined: a void from y -2032 to 2032, no gravity, flight on, no mob spawning. It's a canvas. Pick it when you create a world, fly around, fill it in chunk by chunk, then convert the save when you're done.

## Converting a save

Select a save in the world list and press **Convert world** at the bottom. The mod copies the entire save folder first, so the original stays untouched, then edits the copy:

1. Swaps the world type in `level.dat` for a vanilla one. Seed and structure settings stay as they were.
2. Rewrites the chunks from 4064 blocks tall to 384. The section list, heightmaps and post-processing data all have to be recalculated. Getting this wrong is what makes a converted world hang on the loading screen.
3. Drops chunks that are nothing but air. Left in place they tell the vanilla generator the terrain is already done, and you end up walking into a hole where the void used to be. Remove the record and the new world fills those areas the first time a player gets near. The chunk you're standing in is kept so the spawn point has something to stand on.
4. Turns off permanent flight, turns spawning back on, deletes the mod's settings file.

The result opens without the mod installed.

## How it works

The mod implements its own `WorldGenLevel`. That fake world only knows about the target chunk and one ring of shadow chunks around it, with empty shells above and below so neighbour lookups don't deadlock on palette locks.

Vanilla's `ChunkGenerator` runs against it with the seed, biome source and structure settings you asked for: `createBiomes`, `fillFromNoise`, `buildSurface`, decoration, carving. The blocks don't land in the fake world. They're written back into the real chunk one at a time, and the client gets a chunk packet.

Your world's own generation never runs, so walking away afterwards behaves normally.

## Known limitations

- **Lakes usually regenerate nothing.** In vanilla's pipeline lakes come after surface building. By the time you re-run them the ground is covered in grass and trees, and `canReplace` rejects almost everything. That's a consequence of the order, not something I plan to fix.
- **It overwrites whatever is in the target chunk**, including containers. Don't run it on your base floor.
- **Big ranges are expensive.** 9×9 with full decoration takes tens of seconds on a modest machine and the tick rate will notice. One chunk at a time is the sane default.
- **Run `structure` after the terrain, not before.** Otherwise structures end up half-buried or floating.
- **Saves don't carry across versions.** 26.4.1, 26.1.2 and 1.21.10 use different world formats, and the converter only works within one version.

## Building

```bash
./gradlew build
```

Output lands in `build/libs`. For development, `./gradlew runServer` or `runClient`.

The 26.4.1 and 26.1.2 branches need JDK 25, the 1.21.10 branch needs JDK 21. The first build downloads dependencies and client assets, so give it a few minutes.

## Credits

Made by CATS. The heavy lifting is vanilla's chunk generator and Fabric's event API. Without them this would just be a pile of coordinate math.
