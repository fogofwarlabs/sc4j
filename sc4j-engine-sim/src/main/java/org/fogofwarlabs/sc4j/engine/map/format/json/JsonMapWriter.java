package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.AtomicFileUtils;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.base.json.JsonWriterUtils;
import org.fogofwarlabs.sc4j.engine.content.type.MovementLayer;
import org.fogofwarlabs.sc4j.engine.map.*;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayer;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the engine map model as a map of the engine JSON map format with {@link StandardMapData} as its extension; the counterpart of
 * {@link JsonMapLoader}, which reads the written file back into an equal map.
 * {@snippet :
 * new JsonMapWriter(triggerTypes, sections).write(map, file);
 *}
 * <p>
 * The writer writes every field {@link JsonMapLoader} reads except {@code victory}, {@code content} and {@code playerContent}: the triggers of a
 * victory rule are written as triggers of the map. The legend is the map's legend ({@link StandardMapData#getLegend()}), the terrain before the
 * mod sections changed it, and the rows are the codes of the terrain's tile layer; a map without a legend takes the legend of a tile code from
 * the passability, buildability and elevation of the first tile of the code in row order. The final tiles are written where the terrain has their
 * layer ({@link TerrainLayerKey#FINAL_TILE}), with the columns aligned. The rows take one line each unless all fit one line. A condition or
 * action is written with the first type of the writer's {@link JsonTriggerTypes} that writes it, and so are its player selectors; the mod
 * sections of its {@link JsonMapSections} follow the engine fields in registration order.
 * <p>
 * A map the format cannot hold is an {@link IOException} whose message names the field path: a map without {@link StandardMapData}, a tile
 * layer or exactly one neutral slot, content settings, a tile code that is not in the map's legend, tiles of one code or walk cells of one tile
 * that differ in a map without a legend, a resource container of another slot than the neutral slot or after a unit that is not one, or a
 * condition, action, player selector, region or variable the types, locations or variables of the map cannot name.
 */
public final class JsonMapWriter implements MapWriter {
    /**
     * The value of {@code players} that names every participant of the game.
     */
    private static final @NotNull String ALL_PLAYERS = "all";

    /**
     * The characters of a line up to which an array is written on one line; the terrain rows of a wider map take one line each.
     */
    private static final int LINE_WIDTH = 150;

    private static @NotNull Map<@NotNull String, @Nullable Object> writeGrid(@NotNull TerrainGrid terrain, int walkDivisions) throws IOException {
        GridTopology tileGrid = terrain.getTileGrid();
        Map<String, Object> grid = new LinkedHashMap<>();

        if (tileGrid instanceof SquareGridTopology) {
            grid.put("shape", "square");
        } else if (tileGrid instanceof IsometricGridTopology) {
            grid.put("shape", "isometric");
        } else {
            throw Exceptions.newIOException("grid: the format has no grid shape of {0}.", tileGrid.getClass().getName());
        }

        grid.put("cellWidth", tileGrid.getCellWidth());
        grid.put("cellHeight", tileGrid.getCellHeight());
        grid.put("columns", tileGrid.getColumnCount());
        grid.put("rows", tileGrid.getRowCount());
        grid.put("walkDivisions", walkDivisions);

        return grid;
    }

    /**
     * Returns the number of walk cells along each side of a tile.
     */
    private static int findWalkDivisions(@NotNull TerrainGrid terrain) throws IOException {
        GridTopology tileGrid = terrain.getTileGrid();
        GridTopology walkGrid = terrain.getWalkGrid();
        int walkDivisions = walkGrid.getColumnCount() / tileGrid.getColumnCount();

        if (walkDivisions <= 0 || walkGrid.getColumnCount() != tileGrid.getColumnCount() * walkDivisions ||
            walkGrid.getRowCount() != tileGrid.getRowCount() * walkDivisions) {
            throw Exceptions.newIOException("grid.walkDivisions: the walk grid of {0}x{1} cells does not divide the grid of {2}x{3} tiles.",
                                            walkGrid.getColumnCount(), walkGrid.getRowCount(), tileGrid.getColumnCount(), tileGrid.getRowCount());
        }

        return walkDivisions;
    }

    /**
     * Writes the terrain: the map's legend, or for a map without a legend the legend taken from the terrain, the tile codes of the rows and the
     * final tiles if the terrain has them.
     */
    private static @NotNull Map<@NotNull String, @Nullable Object> writeTerrain(@NotNull TerrainGrid terrain, @NotNull StandardMapData data,
                                                                                int walkDivisions) throws IOException {
        TerrainLayer tiles = terrain.findLayer(TerrainLayerKey.TILE);
        TerrainLayer finalTiles = terrain.findLayer(TerrainLayerKey.FINAL_TILE);
        Map<Character, StandardMapTile> legend = new LinkedHashMap<>(data.getLegend());
        boolean derived = legend.isEmpty();
        List<String> rows = new ArrayList<>();

        if (tiles == null) {
            throw Exceptions.newIOException("terrain: the terrain has no tile layer {0}.", TerrainLayerKey.TILE);
        }

        for (int row = 0; row < tiles.getGrid().getRowCount(); row++) {
            StringBuilder codes = new StringBuilder(tiles.getGrid().getColumnCount());

            for (int column = 0; column < tiles.getGrid().getColumnCount(); column++) {
                char code = (char) tiles.get(column, row);

                if (derived) {
                    StandardMapTile tile = readTile(terrain, column, row, walkDivisions);
                    StandardMapTile entry = legend.putIfAbsent(code, tile);

                    if (entry != null && !entry.equals(tile)) {
                        throw Exceptions.newIOException("terrain.rows[{0}]: the tile {1},{2} differs from the first tile of the code {3}.",
                                                        row, column, row, code);
                    }
                } else if (!legend.containsKey(code)) {
                    throw Exceptions.newIOException("terrain.rows[{0}]: the code {1} of the tile {2},{3} is not in the legend of the map.",
                                                    row, code, column, row);
                }

                codes.append(code);
            }

            rows.add(codes.toString());
        }

        Map<String, Object> entries = new LinkedHashMap<>();
        Map<String, Object> object = new LinkedHashMap<>();

        for (Map.Entry<Character, StandardMapTile> entry : legend.entrySet()) {
            entries.put(String.valueOf(entry.getKey().charValue()), writeTile(entry.getValue()));
        }

        object.put("legend", entries);
        object.put("rows", rows);

        if (finalTiles != null) {
            object.put("tiles", writeFinalTiles(finalTiles));
        }

        return object;
    }

    /**
     * Writes the final tiles: one string per grid row, the tile numbers right-aligned to the longest one with a space between them.
     */
    private static @NotNull List<@NotNull String> writeFinalTiles(@NotNull TerrainLayer tiles) {
        int columns = tiles.getGrid().getColumnCount();
        int numberWidth = 1;
        List<String> rows = new ArrayList<>();

        for (int row = 0; row < tiles.getGrid().getRowCount(); row++) {
            for (int column = 0; column < columns; column++) {
                numberWidth = Math.max(numberWidth, String.valueOf(tiles.get(column, row)).length());
            }
        }

        for (int row = 0; row < tiles.getGrid().getRowCount(); row++) {
            StringBuilder numbers = new StringBuilder(columns * (numberWidth + 1));

            for (int column = 0; column < columns; column++) {
                String number = String.valueOf(tiles.get(column, row));

                numbers.append(column == 0 ? "" : " ").append(" ".repeat(numberWidth - number.length())).append(number);
            }

            rows.add(numbers.toString());
        }

        return rows;
    }

    /**
     * Reads the legend entry of a tile from the terrain: the movement layers that pass its walk cells, whether it is buildable and the elevation
     * of its walk cells.
     */
    private static @NotNull StandardMapTile readTile(@NotNull TerrainGrid terrain, int column, int row, int walkDivisions) throws IOException {
        int firstWalkColumn = column * walkDivisions;
        int firstWalkRow = row * walkDivisions;
        int elevation = terrain.getElevation(firstWalkColumn, firstWalkRow);
        List<MovementLayer> passable = new ArrayList<>();

        for (MovementLayer layer : terrain.getMovementLayers()) {
            if (terrain.isPassable(layer, firstWalkColumn, firstWalkRow)) {
                passable.add(layer);
            }
        }

        for (int walkRow = firstWalkRow; walkRow < firstWalkRow + walkDivisions; walkRow++) {
            for (int walkColumn = firstWalkColumn; walkColumn < firstWalkColumn + walkDivisions; walkColumn++) {
                boolean uniform = terrain.getElevation(walkColumn, walkRow) == elevation;

                for (MovementLayer layer : terrain.getMovementLayers()) {
                    uniform &= terrain.isPassable(layer, walkColumn, walkRow) == terrain.isPassable(layer, firstWalkColumn, firstWalkRow);
                }

                if (!uniform) {
                    throw Exceptions.newIOException("terrain.rows[{0}]: the walk cells of the tile {1},{2} differ.", row, column, row);
                }
            }
        }

        return new StandardMapTile(passable, terrain.isBuildable(column, row), elevation);
    }

    /**
     * Writes a legend entry: {@code passable}, {@code buildable} and {@code elevation}.
     */
    private static @NotNull Map<@NotNull String, @Nullable Object> writeTile(@NotNull StandardMapTile tile) {
        List<String> passable = new ArrayList<>();
        Map<String, Object> object = new LinkedHashMap<>();

        for (MovementLayer layer : tile.getPassableLayers()) {
            passable.add(layer.getId().toString());
        }

        object.put("passable", passable);
        object.put("buildable", tile.isBuildable());
        object.put("elevation", tile.getElevation());

        return object;
    }

    private static int requireNeutralSlot(@NotNull MapModel map) throws IOException {
        if (map.getNeutralSlots().size() != 1) {
            throw Exceptions.newIOException("neutralSlot: the format holds one neutral slot, not {0}.", map.getNeutralSlots().size());
        }

        return map.getNeutralSlots().getFirst();
    }

    private static @NotNull List<@NotNull Object> writeStartLocations(@NotNull MapModel map) {
        List<Object> elements = new ArrayList<>();

        for (StartLocation location : map.getStartLocations()) {
            Map<String, Object> element = new LinkedHashMap<>();

            element.put("slot", location.getSlotIndex());
            element.put("x", location.getX());
            element.put("y", location.getY());

            elements.add(element);
        }

        return elements;
    }

    /**
     * Writes the preplaced units: the resource containers of the neutral slot first ({@code resources}), then the other units ({@code units}).
     */
    private static void writePreplacedUnits(@NotNull MapModel map, int neutralSlot, @NotNull List<@NotNull Object> units,
                                            @NotNull List<@NotNull Object> resources) throws IOException {
        for (PreplacedUnit unit : map.getPreplacedUnits()) {
            Map<String, Object> element = new LinkedHashMap<>();

            element.put("type", unit.getType().getId().toString());

            if (unit.getResourceKind() == null) {
                element.put("slot", unit.getOwnerSlotIndex());
                element.put("x", unit.getX());
                element.put("y", unit.getY());

                units.add(element);

                continue;
            }

            if (unit.getOwnerSlotIndex() != neutralSlot || !units.isEmpty()) {
                throw Exceptions.newIOException("resources[{0}]: a resource container is owned by the neutral slot and placed before the units.",
                                                resources.size());
            }

            element.put("kind", unit.getResourceKind().getId().toString());
            element.put("amount", unit.getResourceAmount());
            element.put("x", unit.getX());
            element.put("y", unit.getY());

            resources.add(element);
        }
    }

    private static @NotNull List<@NotNull Object> writeLocations(@NotNull StandardMapData data) {
        List<Object> elements = new ArrayList<>();

        for (RectangleRegion location : data.getLocations()) {
            Map<String, Object> element = new LinkedHashMap<>();

            element.put("name", location.getName());
            element.put("left", location.getLeft());
            element.put("top", location.getTop());
            element.put("right", location.getRight());
            element.put("bottom", location.getBottom());

            elements.add(element);
        }

        return elements;
    }

    private static @NotNull List<@NotNull Object> writeVariables(@NotNull StandardMapData data) {
        List<Object> elements = new ArrayList<>();

        for (TriggerVariable variable : data.getVariables()) {
            Map<String, Object> element = new LinkedHashMap<>();

            element.put("name", variable.getName());
            element.put("scope", variable.getScope().getMapName());
            element.put("value", variable.getStartValue());

            elements.add(element);
        }

        return elements;
    }


    private final @NotNull JsonTriggerTypes triggerTypes;
    private final @NotNull JsonMapSections sections;

    /**
     * Creates a {@link JsonMapWriter} instance with the engine default trigger types and no mod sections.
     */
    public JsonMapWriter() {
        this(JsonTriggerTypes.STANDARD, JsonMapSections.STANDARD);
    }

    /**
     * Creates a {@link JsonMapWriter} instance with the trigger types and map sections of a mod.
     *
     * @param triggerTypes the condition, action and player selector types the map's triggers are written with
     * @param sections     the mod sections written after the engine fields
     */
    public JsonMapWriter(@NotNull JsonTriggerTypes triggerTypes, @NotNull JsonMapSections sections) {
        this.triggerTypes = triggerTypes;
        this.sections     = sections;
    }

    /**
     * Writes a map file.
     *
     * @param map  the map
     * @param file the map file, replaced if it exists
     * @throws IOException if the file cannot be written or the format cannot hold the map
     */
    @Override
    public void write(@NotNull MapModel map, @NotNull Path file) throws IOException {
        AtomicFileUtils.write(file, this.write(map));
    }

    /**
     * Writes the contents of a map file.
     *
     * @param map the map
     * @return the file contents, UTF-8 JSON text
     * @throws IOException if the format cannot hold the map
     */
    public byte @NotNull [] write(@NotNull MapModel map) throws IOException {
        StandardMapData data = map.find(StandardMapData.KEY);

        if (data == null) {
            throw Exceptions.newIOException("{0}: the map has no data {1}.", map.getName(), StandardMapData.KEY);
        }

        if (!map.getContentSettings().isEmpty()) {
            throw Exceptions.newIOException("content: the writer does not write content settings.");
        }

        TerrainGrid terrain = map.getTerrain();
        int walkDivisions = findWalkDivisions(terrain);
        int neutralSlot = requireNeutralSlot(map);
        List<Object> units = new ArrayList<>();
        List<Object> resources = new ArrayList<>();
        Map<String, Object> root = new LinkedHashMap<>();

        writePreplacedUnits(map, neutralSlot, units, resources);

        root.put("format", JsonMapLoader.FORMAT);
        root.put("version", JsonMapLoader.VERSION);
        root.put("name", map.getName());
        root.put("tileset", data.getTilesetName());
        root.put("grid", writeGrid(terrain, walkDivisions));
        root.put("terrain", writeTerrain(terrain, data, walkDivisions));
        root.put("neutralSlot", neutralSlot);
        root.put("startLocations", writeStartLocations(map));
        root.put("units", units);
        root.put("resources", resources);
        root.put("locations", writeLocations(data));
        root.put("variables", writeVariables(data));
        root.put("triggers", this.writeTriggers(map, data));

        for (String name : this.sections.getNames()) {
            JsonSectionWriter writer = this.sections.findWriter(name);
            Object value = writer != null ? writer.write(map) : null;

            if (value != null) {
                root.put(name, value);
            }
        }

        try {
            return JsonWriterUtils.write(root, LINE_WIDTH).getBytes(StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: a section value is not a JSON value.", map.getName());
        }
    }

    private @NotNull List<@NotNull Object> writeTriggers(@NotNull MapModel map, @NotNull StandardMapData data) throws IOException {
        List<Object> elements = new ArrayList<>();

        for (Trigger trigger : data.getTriggers()) {
            String location = JsonObjectReader.getElementLocation("triggers", elements.size());
            TriggerRecords records = trigger.getRecords();
            List<Object> conditions = new ArrayList<>();
            List<Object> actions = new ArrayList<>();
            Map<String, Object> element = new LinkedHashMap<>();

            if (!trigger.isForAllPlayers() && trigger.getPlayerSlots().isEmpty()) {
                throw Exceptions.newIOException("{0}.players: the trigger runs for no player.", location);
            }

            for (int index = 0; index < records.getConditionCount(); index++) {
                conditions.add(this.writeCondition(records.getCondition(index), JsonObjectReader.getElementLocation(location + ".conditions", index),
                                                   map));
            }

            for (int index = 0; index < records.getActionCount(); index++) {
                actions.add(this.writeAction(records.getAction(index), JsonObjectReader.getElementLocation(location + ".actions", index), map));
            }

            element.put("players", trigger.isForAllPlayers() ? ALL_PLAYERS : trigger.getPlayerSlots());
            element.put("repeating", trigger.isRepeating());
            element.put("conditions", conditions);
            element.put("actions", actions);

            elements.add(element);
        }

        return elements;
    }

    private @NotNull Map<@NotNull String, @Nullable Object> writeCondition(@NotNull TriggerCondition condition, @NotNull String location,
                                                                           @NotNull MapModel map) throws IOException {
        for (String name : this.triggerTypes.getConditionNames()) {
            JsonConditionWriter writer = this.triggerTypes.findConditionWriter(name);
            JsonTriggerFieldWriter fields = new JsonTriggerFieldWriter(location, this.triggerTypes, map);

            if (writer != null && writer.write(condition, fields)) {
                return fields.toTypedObject(name);
            }
        }

        throw Exceptions.newIOException("{0}: no condition type writes {1}.", location, condition.getClass().getName());
    }

    private @NotNull Map<@NotNull String, @Nullable Object> writeAction(@NotNull TriggerAction action, @NotNull String location,
                                                                        @NotNull MapModel map) throws IOException {
        for (String name : this.triggerTypes.getActionNames()) {
            JsonActionWriter writer = this.triggerTypes.findActionWriter(name);
            JsonTriggerFieldWriter fields = new JsonTriggerFieldWriter(location, this.triggerTypes, map);

            if (writer != null && writer.write(action, fields)) {
                return fields.toTypedObject(name);
            }
        }

        throw Exceptions.newIOException("{0}: no action type writes {1}.", location, action.getClass().getName());
    }
}
