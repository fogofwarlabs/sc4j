/**
 * Reads the resources of the engine standard data pack, format {@code 1}: a folder, a zip archive or class loader resources (a mod's own jar) of JSON
 * definitions, PNG and JPEG pictures and WAV or Ogg Vorbis sounds that a mod without its own data format ships.
 * {@link org.fogofwarlabs.sc4j.engine.resource.pack.PackSource} reads the files, {@link org.fogofwarlabs.sc4j.engine.resource.pack.PackManifest} the
 * manifest and {@link org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets} is the typed resource provider over them. The content definitions file
 * of a pack and its animations are read by the simulation's {@code engine.pack}.
 * <p>
 * The pack root holds {@code pack.json}:
 * {@snippet lang = "json":
 * {
 *   "format": 1,
 *   "namespace": "knights",
 *   "spriteSheets": {"footman": "units/footman.json", "footman-2x": "units/footman-2x.json", "fx_smoke": "effects/fx_smoke.json"},
 *   "sounds": {"sword_hit": "sound/sword_hit.wav"},
 *   "palettes": {"terrain": "palettes/terrain.json"},
 *   "stringTables": {"en": "text/en.json"},
 *   "tilesets": {"meadow": "tiles/meadow.json"},
 *   "fonts": {"body": "fonts/body.json"},
 *   "pictures": {"screens/menu": "screens/menu.png", "hud/panel": "hud/panel.json"},
 *   "files": {"dialogs/main-menu": "dialogs/main-menu.json"},
 *   "content": "content.json"
 * }
 *}
 * Only {@code format} is required. {@code namespace} is the content namespace of the pack's content definitions file {@code content}. Every
 * other field is a resource section: a map from the id of a resource (its {@link org.fogofwarlabs.sc4j.engine.resource.ResourceKey}) to its
 * pack path. Each resource type the pack offers reads one section: the engine types read {@code spriteSheets}, {@code palettes},
 * {@code tilesets} (tile graphics and tileset legends), {@code pictures}, {@code sounds}, {@code stringTables}, {@code fonts} and
 * {@code files} (raw files such as dialog definitions, which a client reads itself); a mod adds a type with its own section and loader
 * ({@link org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets#addType}), such as the particle styles of the engine client in the section
 * {@code particles}. The order of the sections and of their entries is free. A palette file is a JSON array of {@code "#RRGGBB"} or
 * {@code "#AARRGGBB"} strings, a string table file a JSON array of strings, a sound an uncompressed PCM WAV file or an Ogg Vorbis file, kept
 * undecoded ({@link org.fogofwarlabs.sc4j.engine.resource.audio.EncodedSound}).
 * <p>
 * A sprite sheet definition gives its layers, the frame grid and the anchor; its {@code animations} are read with the content
 * ({@code engine.pack}), other fields are ignored:
 * {@snippet lang = "json":
 * {
 *   "layers": [{"role": "color", "image": "footman.png"},
 *              {"role": "team_mask", "image": "footman_team.png"},
 *              {"role": "shadow", "image": "footman_shadow.png", "channel": "alpha"}],
 *   "frameWidth": 72, "frameHeight": 72, "columns": 14, "rows": 8,
 *   "anchor": {"x": 32, "y": 52}
 * }
 *}
 * Each layer names its role ({@code color}, {@code team_mask}, {@code shadow} or a role the mod adds,
 * {@link org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets#addLayerRole}) and its picture of the whole grid, relative to the
 * definition's folder; each role once. A colour or data role keeps the picture's colours; a scalar role, such as a team mask or a shadow,
 * keeps one channel, {@code "channel"} {@code red} (grey for a greyscale picture), {@code green}, {@code blue} or {@code alpha}. Without
 * {@code "channel"} every scalar role reads {@code red}, a shadow and a role the mod adds too. A palette picture reads through its palette
 * colours and transparency. Frame {@code row * columns + column} is the grid cell at that row and column; with {@code "trimmed": true} every
 * frame is cut to its visible pixels, equal frames are stored once and every stored frame has a transparent border of its edge colours.
 * Linear sampling blends the pixels at a cell's edge with the neighbouring cell: a sheet that is not trimmed leaves one transparent pixel at
 * the edges of its cells, or is drawn with a sampling that keeps the pixels of an enlarged picture sharp.
 * <p>
 * A tileset definition ({@link org.fogofwarlabs.sc4j.engine.resource.ResourceTypes#TILE_GRAPHICS},
 * {@link org.fogofwarlabs.sc4j.engine.resource.ResourceTypes#TILESET_LEGEND}) gives its picture of tiles in a grid, tile
 * {@code row * columns + column}, the tile size, the tile footprint ({@code "square"} or {@code "diamond"},
 * {@link org.fogofwarlabs.sc4j.engine.resource.graphics.TileShape}) and per one-character tile code of the engine map format the tile
 * indices of its variants:
 * {@snippet lang = "json":
 * {"image": "meadow.png", "tileWidth": 32, "tileHeight": 32, "shape": "square", "tiles": {".": [0, 1, 2], "#": [3]}}
 *}
 * A font definition ({@link org.fogofwarlabs.sc4j.engine.resource.ResourceTypes#FONT}) gives its glyph sheet of equal cells and the
 * characters of the cells in row-major order; the alpha channel is the coverage. Each glyph is the box of the cell's pixels that are not
 * fully transparent; the pen advances by its width plus {@code spacing} (default {@code 1}), an empty cell by {@code spaceAdvance}
 * (default half the cell width); {@code lineHeight} defaults to the cell height:
 * {@snippet lang = "json":
 * {"image": "body.png", "cellWidth": 8, "cellHeight": 12, "characters": " !0123456789ABC", "lineHeight": 13, "spaceAdvance": 4}
 *}
 * A picture ({@link org.fogofwarlabs.sc4j.engine.resource.ResourceTypes#PICTURE}) is a PNG or JPEG file, a plain picture, or a JSON picture
 * definition that gives its pictures relative to its own folder, an optional team colour mask (the red channel of its picture, grey for a
 * greyscale picture), an optional anchor (for a cursor its hot spot) and optional nine-slice borders, each border {@code 0} by default:
 * {@snippet lang = "json":
 * {"image": "panel.png", "teamMask": "panel_team.png", "anchor": {"x": 2, "y": 2},
 *  "borders": {"left": 12, "top": 12, "right": 12, "bottom": 12}}
 *}
 * A font, picture, sprite sheet or tileset may have detail versions for displays with more than one pixel per unit: the same resource drawn
 * at a whole multiple {@code n} of its size ({@code 2} up to {@code 4}), under the id {@code <id>-<n>x} in the same section, for example
 * {@code "body-2x": "fonts/body-2x.json"} or {@code "hud/panel-2x": "hud/panel-2x.json"}. A detail font's line height is {@code n} times the
 * font's; a detail picture is {@code n} times the picture's width and height, with its own team colour mask, and its anchor and borders are
 * {@code n} times the picture's; a detail sprite sheet has the sheet's grid and layers with a frame size and anchor {@code n} times the
 * sheet's, and each of the two is trimmed or not; a detail tileset has the tileset's tiles and shape at {@code n} times the tile size (its
 * tile codes are the tileset's). The client lays a resource out at its own size and draws it from the detail that matches the display's pixels
 * per unit; a resource without details is scaled.
 * <p>
 * Every picture a definition names is a PNG or JPEG file, told by its contents; a picture of another format is refused. Every failure is an
 * {@link java.io.IOException} that names the file and the field; a resource id the pack does not list, or a type the pack does not offer, is a
 * {@link org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException}.
 */
package org.fogofwarlabs.sc4j.engine.resource.pack;
