/**
 * Reads the content of the engine standard data pack, format {@code 1}: the content definitions file that {@code pack.json} names
 * ({@link org.fogofwarlabs.sc4j.engine.pack.PackContentReader}, {@link org.fogofwarlabs.sc4j.engine.pack.PackContent}) with its animation
 * library, whose animations are the JSON animations of the pack's sprite sheets. The pack files, the manifest and the resources are read by
 * {@code resource.pack} ({@link org.fogofwarlabs.sc4j.engine.resource.pack.PackAssets}); this package reads no picture or sound.
 * <p>
 * The animation library of a content file is its {@code animationKinds} section, an array of the names of the kinds the file adds to the
 * engine kinds {@code idle}, {@code walk}, {@code attack} and {@code construct} (bare in the pack's namespace or a qualified
 * {@code other:name}; a bare engine kind name names the engine kind), and its {@code animationSets} section, which maps the name of each set
 * to an object with the {@code spriteSheet} that holds its animations (default the set's own name), or is an array of set names. The visual
 * types of the file ({@code visuals}) name their sprite sheet ({@code spriteSheet}, default the visual's own name), its facing rows
 * ({@code facings}, default {@code 1}) and their set by its content id ({@code animationSet}); a unit type and the motion profile of a projectile
 * name their visual ({@code visual}). An animation names sound and visual types by content id, so every link is an id and the order of the
 * sections is free:
 * {@snippet lang = "json":
 * {
 *   "format": 1,
 *   "animationKinds": ["collapse"],
 *   "animationSets": {"footman": {}, "guard": {"spriteSheet": "footman"}, "fx_smoke": {}},
 *   "sounds": ["sword_hit"],
 *   "visuals": {"footman": {"facings": 8, "animationSet": "footman"}, "fx_smoke": {"animationSet": "fx_smoke"}},
 *   "units": {"footman": {"visual": "footman"}}
 * }
 *}
 * A set whose sprite sheet definition has {@code animations} is also one animation program of the set's id, the sheet's animations in file
 * order:
 * {@snippet lang = "json":
 * {
 *   "image": "footman.png", "frameWidth": 72, "frameHeight": 72, "columns": 14, "rows": 8, "anchor": {"x": 32, "y": 52},
 *   "animations": {
 *     "idle": [{"frame": 0}, {"waitRandom": [30, 70]}, {"frame": 1}, {"wait": 10}, {"jump": "idle"}],
 *     "death": [{"frame": 10}, {"sound": "sword_hit"}, {"wait": 4}, {"end": true}]
 *   }
 * }
 *}
 * An animation whose name is the name of an engine kind or of a kind of the file is that kind's animation of the set. A {@code frame} number is a
 * column ({@code 0} up to {@code columns - 1}); the row is the facing, which the client picks from the entity's heading when the visual has more
 * than one facing row. One instruction is one object with one keyword: {@code frame}, {@code wait}, {@code waitRandom} {@code [a, b]}, {@code jump}
 * label, {@code randomJump} label with {@code chance} (in {@code 256}), {@code call} label, {@code return true}, {@code end true}, {@code sound}
 * sound type id, {@code attack} weapon mount index (among the unit's {@code weapons}), and {@code move} distance in world units. A label is the
 * name of an animation of the same sheet or an inline {@code {"label": name}}. A mod adds keywords with
 * {@link org.fogofwarlabs.sc4j.engine.pack.PackInstructionType}.
 * <p>
 * The content definitions file ({@link org.fogofwarlabs.sc4j.engine.pack.PackContentReader#read}, format {@code 1}) defines content types,
 * read through the content schema of the mod ({@link org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema}): every registered kind
 * that data files may declare is a section named by the kind name, and every registered property of the kind is a field named by the property
 * name, the engine's and the mod's alike. A section maps the name of each type to an object of its property values, or is an array of names
 * for types that keep every default; the file order is the registration order within a kind. A declared name is bare or qualified with the
 * pack's namespace; a type is {@code namespace:name}. A reference to a type is its content id, a bare name in the pack's namespace; it names a
 * type of the file or one registered in the schema before the file was read:
 * {@snippet lang = "json":
 * {
 *   "format": 1,
 *   "resourceKinds": ["gold"],
 *   "orders": {"idle": {"targetKind": "none"}, "move": {"targetKind": "point-or-unit", "queueable": true}},
 *   "motionProfiles": {"walker": {"topSpeed": 320, "acceleration": 64, "stoppingDistance": 1024, "turnRate": 40}},
 *   "weapons": {"spear": {"damage": 7, "cooldown": 22, "maximumRange": 20, "targets": {"layers": ["ground"]}},
 *               "stone": {"damage": 4, "maximumRange": 88, "splash": [{"radius": 6, "percent": 100}, {"radius": 18, "percent": 25}]}},
 *   "upgrades": {"armor": {"cost": {"gold": {"first": 100, "increment": 50}}, "time": 600, "maximumLevel": 3}},
 *   "capacityKinds": {"supply": {"perFaction": true}},
 *   "factions": {"valley": {"worker": "farmer", "townHall": "hall", "capacityProvider": "barn", "resourceKinds": ["gold"],
 *                           "startUnits": ["farmer", "farmer"]}},
 *   "units": {"farmer": {"faction": "valley", "motionProfile": "walker", "hitPoints": 40, "sightRange": 7, "cost": {"gold": 50},
 *                        "buildTime": 60, "capacityUsed": {"supply": 1}, "collision": {"left": 6, "up": 6, "right": 6, "down": 6},
 *                        "tags": ["worker"], "idleOrder": "idle"},
 *             "hall": {"faction": "valley", "hitPoints": 600, "capacityProvided": {"supply": 10}, "footprint": {"width": 3, "height": 3},
 *                      "collision": {"left": 47, "up": 47, "right": 47, "down": 47}, "tags": ["structure", "resource-depot"]},
 *             "archer": {"faction": "valley", "weapons": ["spear", {"weapon": "stone", "targets": {"layers": ["air"]}}]}},
 *   "requirements": {"farmer": [{"actor": "hall"}], "barracks": [{"actor": "farmer"}, {"completed": "hall"}]}
 * }
 *}
 * The engine sections are {@code units}, {@code weapons}, {@code motionProfiles}, {@code visuals}, {@code upgrades}, {@code techs},
 * {@code orders}, {@code sounds}, {@code factions}, {@code resourceKinds}, {@code damageKinds}, {@code unitTags}, {@code movementLayers} and
 * {@code capacityKinds}, beside the animation sections {@code animationKinds} and {@code animationSets} above; their fields are the engine properties
 * ({@code UnitProperties} and the other property declarations of {@code content.definition}). A value is written by the family of its property: an
 * integer, {@code true} or {@code false}, a content id, an object from content ids to amounts (a cost, {@code capacityProvided},
 * {@code capacityUsed}, {@code gatherAmounts}), an array of content ids (a type set such as {@code tags} and {@code acceptedResources}, a constant
 * list such as {@code resourceKinds} and {@code startUnits} of a faction), an object from key names to content ids (a keyed reference), or the form
 * of a value object: a footprint ({@code width}, {@code height} in cells), a collision box ({@code left}, {@code up}, {@code right}, {@code down} in
 * world units), weapon mounts (weapon ids or objects of {@code weapon} and {@code targets}), a target filter ({@code layers}, {@code tags},
 * {@code excludedTags}), a splash profile (rings of {@code radius} and {@code percent}), a level curve (a number, {@code first} and
 * {@code increment}, or one value per level) and a level cost (resource kind ids to level curves). A bare id that names no type in the pack's
 * namespace names the type of the engine namespace, such as the engine tags {@code worker}, {@code structure}, {@code resource-depot},
 * {@code resource-container}, {@code detector} and the layers {@code ground} and {@code air}. An absent value is the default of its property; a field
 * or section name the schema does not have is an error. A requirement lists the conditions that must all hold to build or train a unit type, each one
 * object: {@code actor} (a unit type id or an array of them: the producing or building unit), {@code completed} (a unit type id, with an optional
 * {@code count}, default {@code 1}) or {@code anyOf} (an array of conditions).
 * <p>
 * Every failure is an {@link java.io.IOException} that names the file and the field.
 */
package org.fogofwarlabs.sc4j.engine.pack;
