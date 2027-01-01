package org.fogofwarlabs.sc4j.engine.map.format.json;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.content.property.PropertyReadContext;
import org.fogofwarlabs.sc4j.engine.content.property.TypeProperty;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentSchema;
import org.fogofwarlabs.sc4j.engine.content.table.ContentSettings;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.map.*;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.IsometricGridTopology;
import org.fogofwarlabs.sc4j.engine.map.grid.SquareGridTopology;
import org.fogofwarlabs.sc4j.engine.pack.PackContentReader;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainGrid;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayer;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Reads maps of the engine JSON map format into the engine map model with {@link StandardMapData} as its extension
 * ({@link StandardMapData#KEY}); the engine default {@link MapLoader}. A map names types by content id ({@code namespace:name}, such as
 * {@code "example:ore-field"}) and properties by name, resolved against a content schema.
 * {@snippet :
 * MapModel map = new JsonMapLoader(definition.getContent()).load(file);
 *}
 * <p>
 * The file is one object (format {@value #FORMAT}, version {@value #VERSION}); a field that no part of the format reads is an error, in every
 * object of the file:
 * <ul>
 *     <li>{@code format}, {@code version}: the format name and version.</li>
 *     <li>{@code name}, {@code tileset}: the map name and the name of its tileset graphics.</li>
 *     <li>{@code grid}: the map's topology, an object with {@code shape} ({@code "square"} or {@code "isometric"}), {@code cellWidth} and
 *     {@code cellHeight} (world units; equal for square cells, even for diamonds), {@code columns}, {@code rows} and {@code walkDivisions}, the walk
 *     cells along each side of a tile ({@link GridTopology#subdivide}).</li>
 *     <li>{@code terrain}: {@code legend}, an object from one-character tile codes to {@code passable} (an array of the movement layers whose units
 *     pass the tile, such as {@code ["sc4j:ground"]}; default none), {@code buildable} (default {@code false}) and {@code elevation} ({@code 0} up to
 *     {@value TerrainLayer#MAXIMUM_VALUE}, default {@code 0}); {@code rows}, one string of {@code columns} codes per grid row, the first row
 *     first; and the optional {@code tiles}, the final tiles. Every walk cell of a tile gets the tile's passability and elevation; the tile's
 *     code is its value in the terrain's tile layer ({@link TerrainLayerKey#TILE}). The legend is kept as
 *     {@link StandardMapData#getLegend()}.</li>
 *     <li>{@code terrain.tiles}: the final tile of every cell, one string per grid row like {@code rows}, of {@code columns} tile numbers with
 *     one or more spaces between them, such as {@code " 14  29 104"}. A tile number is the index of the picture in the tileset, {@code 0} up to
 *     {@value TerrainLayerKey#LARGEST_MAXIMUM_VALUE}, read into the layer {@link TerrainLayerKey#FINAL_TILE}; the rules read only the legend
 *     and the codes. The terrain of a map without the field has no such layer.</li>
 *     <li>{@code neutralSlot}: the map's neutral slot, which owns the resources ({@link MapModel#getNeutralSlots()}).</li>
 *     <li>{@code startLocations}: objects with {@code slot}, {@code x}, {@code y}.</li>
 *     <li>{@code units}: preplaced units, objects with {@code type}, {@code slot}, {@code x}, {@code y}.</li>
 *     <li>{@code resources}: resource containers, objects with {@code type}, {@code kind}, {@code amount} ({@code 0} or more), {@code x},
 *     {@code y}; preplaced units of the neutral slot, placed before the {@code units}.</li>
 *     <li>{@code locations}: objects with {@code name}, {@code left}, {@code top}, {@code right}, {@code bottom} (world units, inclusive), read as
 *     {@link RectangleRegion}s.</li>
 *     <li>{@code variables}: optional numbers the triggers keep, objects with {@code name}, {@code scope} ({@code "game"}, the default, for one
 *     value or {@code "player"} for one value of each player) and {@code value}, the start value (default {@code 0}), read as
 *     {@link TriggerVariable}s.</li>
 *     <li>{@code victory}: {@code "annihilation"}, {@code "elimination"} or {@code "none"} (default); the triggers of
 *     {@link StandardTriggerUtils} placed before the map's own.</li>
 *     <li>{@code content}: optional content settings, an object from kind names to objects from type ids to objects from property names to values,
 *     as in a pack's content file ({@link PackContentReader}); each value replaces the property's initial
 *     value.</li>
 *     <li>{@code playerContent}: optional per-player settings, objects with {@code slot} and, like {@code content}, kind names to type ids to
 *     per-player property names to values, such as {@code "units": {"example:north-archer": {"available": false}}}.</li>
 *     <li>The mod sections of the loader's {@link JsonMapSections} (default {@link JsonMapSections#STANDARD}, none), read after the fields
 *     above in registration order into the map being built ({@link JsonSectionReader}); a section that is missing or {@code null} is not
 *     read.</li>
 *     <li>{@code triggers}: objects with {@code players} ({@code "all"} or an array of slots), {@code repeating} (default {@code false}),
 *     {@code conditions} and {@code actions}. A condition or action names its {@code type} among the loader's {@link JsonTriggerTypes}
 *     (default {@link JsonTriggerTypes#STANDARD}) and the fields its reader reads ({@link JsonTriggerFieldReader}). The triggers are read last, so
 *     that they can name what the mod sections hold.</li>
 * </ul>
 * Positions are world units and must lie in a cell of the map.
 * <p>
 * Every violation of the format is an {@link IOException} whose message names the file and the field path.
 */
public final class JsonMapLoader implements MapLoader {
    /**
     * The format name of the engine map format.
     */
    public static final @NotNull String FORMAT = "sc4j-map";
    /**
     * The version of the engine map format this loader reads.
     */
    public static final int VERSION = 1;

    /**
     * The field names of the map object that are no mod sections.
     */
    private static final @NotNull Set<@NotNull String> MAP_FIELDS = Set.of("format", "version", "name", "tileset", "grid", "terrain",
                                                                           "neutralSlot", "startLocations", "units", "resources",
                                                                           "locations", "variables", "victory", "triggers", "content",
                                                                           "playerContent");

    /**
     * The pattern of a final tile, a number of at most the digits of {@link TerrainLayerKey#LARGEST_MAXIMUM_VALUE}.
     */
    private static final @NotNull Pattern FINAL_TILE_PATTERN = Pattern.compile("[0-9]{1,5}");
    /**
     * The pattern of the gap between two final tiles of a row.
     */
    private static final @NotNull Pattern FINAL_TILE_GAP_PATTERN = Pattern.compile(" +");

    /**
     * The grid shape of square cells.
     */
    private static final @NotNull String SQUARE_SHAPE = "square";
    /**
     * The grid shape of diamond cells.
     */
    private static final @NotNull String ISOMETRIC_SHAPE = "isometric";

    /**
     * The slot of a type setting that holds for every player.
     */
    private static final int NO_SLOT = -1;

    /**
     * The value of {@code players} that names every participant of the game.
     */
    private static final @NotNull String ALL_PLAYERS = "all";

    /**
     * Checks that the position of an element lies in a cell of the map.
     */
    private static void requireOnMap(@NotNull JsonObjectReader element, @NotNull GridTopology topology) throws IOException {
        int x = element.getInt("x");
        int y = element.getInt("y");

        if (!topology.contains(topology.findColumn(x, y), topology.findRow(x, y))) {
            throw Exceptions.newIOException("{0}: the position {1},{2} lies in no cell of the map.", element.getLocation(), x, y);
        }
    }

    private static int requireSlot(int slot, @NotNull String location) throws IOException {
        if (slot < 0) {
            throw Exceptions.newIOException("{0}: invalid player slot {1}.", location, slot);
        }

        return slot;
    }


    /**
     * Checks whether a field name is a field of the engine map format.
     *
     * @param name the field name
     * @return {@code true} if a map object may have the field without a section, {@code false} otherwise
     */
    static boolean isEngineField(@NotNull String name) {
        return MAP_FIELDS.contains(name);
    }


    private final @NotNull ContentSchema schema;
    private final @NotNull JsonTriggerTypes triggerTypes;
    private final @NotNull JsonMapSections sections;

    /**
     * Creates a {@link JsonMapLoader} instance over a content schema with the engine default trigger types and no mod sections.
     *
     * @param schema the content schema, which also resolves the types
     */
    public JsonMapLoader(@NotNull ContentSchema schema) {
        this(schema, JsonTriggerTypes.STANDARD, JsonMapSections.STANDARD);
    }

    /**
     * Creates a {@link JsonMapLoader} instance over a content schema and the trigger types of a mod
     * ({@link JsonTriggerTypes#createStandardBuilder()}), without mod sections.
     *
     * @param schema       the content schema, which also resolves the types
     * @param triggerTypes the condition, action and player selector types the map's triggers may name
     */
    public JsonMapLoader(@NotNull ContentSchema schema, @NotNull JsonTriggerTypes triggerTypes) {
        this(schema, triggerTypes, JsonMapSections.STANDARD);
    }

    /**
     * Creates a {@link JsonMapLoader} instance over a content schema and the trigger types and map sections of a mod.
     *
     * @param schema       the content schema, which also resolves the types
     * @param triggerTypes the condition, action and player selector types the map's triggers may name
     * @param sections     the mod sections the map may have
     */
    public JsonMapLoader(@NotNull ContentSchema schema, @NotNull JsonTriggerTypes triggerTypes, @NotNull JsonMapSections sections) {
        this.schema       = schema;
        this.triggerTypes = triggerTypes;
        this.sections     = sections;
    }

    /**
     * Loads a map file.
     *
     * @param file the map file
     * @return the loaded map
     * @throws IOException if the file cannot be read or is not a map of the format
     */
    @Override
    public @NotNull MapModel load(@NotNull LocalFile file) throws IOException {
        return this.read(file.readAllBytes(), file.getLocation());
    }

    /**
     * Reads a map from the contents of a map file.
     *
     * @param contents the file contents
     * @param location the file location, for diagnostics
     * @return the map
     * @throws IOException if the contents are not a map of the format
     */
    public @NotNull MapModel read(byte @NotNull [] contents, @NotNull String location) throws IOException {
        JsonObjectReader map = JsonObjectReader.parse(contents, location);

        if (!FORMAT.equals(map.getText("format")) || map.getInt("version") != VERSION) {
            throw Exceptions.newIOException("{0}: not a map of format {1} version {2}.", location, FORMAT, VERSION);
        }

        JsonObjectReader terrainObject = map.getObject("terrain");
        Map<Character, StandardMapTile> legend = this.readLegend(terrainObject.getObject("legend"));
        TerrainGrid terrain = this.readTerrain(map.getObject("grid"), terrainObject, legend);
        GridTopology topology = terrain.getTileGrid();
        int neutralSlot = requireSlot(map.getInt("neutralSlot"), map.getLocation("neutralSlot"));
        StandardMapData data = new StandardMapData(map.getText("tileset"), legend, this.readLocations(map, topology), this.readVariables(map),
                                                   List.of());
        MapModel.Builder builder = new MapModel.Builder(map.getText("name"), terrain).setContentSettings(this.readContentSettings(map))
                                                                                     .addNeutralSlot(neutralSlot)
                                                                                     .set(StandardMapData.KEY, data);

        this.readStartLocations(map, topology, builder);
        this.readResources(map, topology, neutralSlot, builder);
        this.readUnits(map, topology, builder);
        this.readSections(map, terrain, builder);

        builder.set(StandardMapData.KEY, builder.get(StandardMapData.KEY).withTriggers(this.readTriggers(map, builder)));

        map.checkNoOtherFields();

        return builder.build();
    }

    /**
     * Reads the legend: the terrain of each tile code in legend order.
     */
    private @NotNull Map<@NotNull Character, @NotNull StandardMapTile> readLegend(@NotNull JsonObjectReader legend) throws IOException {
        Map<Character, StandardMapTile> tiles = new LinkedHashMap<>();

        for (Object name : legend.getNames()) {
            String code = String.valueOf(name);

            if (code.length() != 1) {
                throw Exceptions.newIOException("{0}: a tile code is one character.", legend.getLocation(code));
            }

            tiles.put(code.charAt(0), this.readTile(legend.getObject(code)));
        }

        return tiles;
    }

    /**
     * Reads a legend entry.
     */
    private @NotNull StandardMapTile readTile(@NotNull JsonObjectReader tile) throws IOException {
        int elevation = tile.getInt("elevation", 0);
        List<?> passable = tile.findArray("passable");
        List<MovementLayer> layers = new ArrayList<>();

        if (elevation < 0 || elevation > TerrainLayer.MAXIMUM_VALUE) {
            throw Exceptions.newIOException("{0}: elevation {1} outside 0 to {2}.",
                                            tile.getLocation("elevation"), elevation, TerrainLayer.MAXIMUM_VALUE);
        }

        if (passable != null) {
            for (int index = 0; index < passable.size(); index++) {
                String layerLocation = JsonObjectReader.getElementLocation(tile.getLocation("passable"), index);

                layers.add(this.findType(MovementLayer.KIND, JsonObjectReader.toText(passable.get(index), layerLocation), layerLocation));
            }
        }

        StandardMapTile read = new StandardMapTile(layers, tile.getBoolean("buildable", false), elevation);

        tile.checkNoOtherFields();

        return read;
    }

    private @NotNull TerrainGrid readTerrain(@NotNull JsonObjectReader grid, @NotNull JsonObjectReader terrainObject,
                                             @NotNull Map<@NotNull Character, @NotNull StandardMapTile> legend) throws IOException {
        int columns = grid.getInt("columns");
        int rows = grid.getInt("rows");
        int walkDivisions = grid.getInt("walkDivisions");
        GridTopology tileGrid = readGrid(grid, columns, rows);
        GridTopology walkGrid;

        try {
            walkGrid = tileGrid.subdivide(walkDivisions);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid walk divisions {1}.", grid.getLocation("walkDivisions"), walkDivisions);
        }

        List<String> codeRows = terrainObject.getTextList("rows");
        TerrainGrid terrain = new TerrainGrid(tileGrid, walkGrid);
        TerrainLayer tiles = terrain.addLayer(TerrainLayerKey.TILE);

        if (codeRows.size() != rows) {
            throw Exceptions.newIOException("{0}: {1} rows for {2} grid rows.", terrainObject.getLocation("rows"), codeRows.size(), rows);
        }

        for (int row = 0; row < rows; row++) {
            String codeRow = codeRows.get(row);
            String rowLocation = terrainObject.getLocation("rows") + "[" + row + "]";

            if (codeRow.length() != columns) {
                throw Exceptions.newIOException("{0}: {1} tiles for {2} grid columns.", rowLocation, codeRow.length(), columns);
            }

            for (int column = 0; column < columns; column++) {
                char code = codeRow.charAt(column);
                StandardMapTile tile = legend.get(code);

                if (tile == null) {
                    throw Exceptions.newIOException("{0}: the tile code {1} is not in the legend.", rowLocation, code);
                }

                tiles.set(column, row, code);
                setTile(tile, terrain, column, row, walkDivisions);
            }
        }

        if (terrainObject.get("tiles") != null) {
            readFinalTiles(terrainObject, terrain.addLayer(TerrainLayerKey.FINAL_TILE));
        }

        grid.checkNoOtherFields();
        terrainObject.checkNoOtherFields();

        return terrain;
    }

    /**
     * Reads the final tiles of the terrain object into their layer: one string per grid row with the tile number of each column.
     */
    private static void readFinalTiles(@NotNull JsonObjectReader terrain, @NotNull TerrainLayer tiles) throws IOException {
        List<String> tileRows = terrain.getTextList("tiles");
        int columns = tiles.getGrid().getColumnCount();
        int rows = tiles.getGrid().getRowCount();

        if (tileRows.size() != rows) {
            throw Exceptions.newIOException("{0}: {1} rows for {2} grid rows.", terrain.getLocation("tiles"), tileRows.size(), rows);
        }

        for (int row = 0; row < rows; row++) {
            String tileRow = tileRows.get(row).strip();
            String[] numbers = tileRow.isEmpty() ? new String[0] : FINAL_TILE_GAP_PATTERN.split(tileRow);
            String rowLocation = JsonObjectReader.getElementLocation(terrain.getLocation("tiles"), row);

            if (numbers.length != columns) {
                throw Exceptions.newIOException("{0}: {1} final tiles for {2} grid columns.", rowLocation, numbers.length, columns);
            }

            for (int column = 0; column < columns; column++) {
                int tile = FINAL_TILE_PATTERN.matcher(numbers[column]).matches() ? Integer.parseInt(numbers[column]) : -1;

                if (tile < 0 || tile > tiles.getMaximumValue()) {
                    throw Exceptions.newIOException("{0}: the final tile {1} of the column {2} is not a number of 0 to {3}.",
                                                    rowLocation, numbers[column], column, tiles.getMaximumValue());
                }

                tiles.set(column, row, tile);
            }
        }
    }

    /**
     * Creates the topology of the grid object's shape and cell size.
     */
    private static @NotNull GridTopology readGrid(@NotNull JsonObjectReader grid, int columns, int rows) throws IOException {
        String shape = grid.getText("shape");
        int cellWidth = grid.getInt("cellWidth");
        int cellHeight = grid.getInt("cellHeight");

        if (SQUARE_SHAPE.equals(shape) && cellWidth != cellHeight) {
            throw Exceptions.newIOException("{0}: a square cell of {1}x{2}.", grid.getLocation(), cellWidth, cellHeight);
        }

        if (!SQUARE_SHAPE.equals(shape) && !ISOMETRIC_SHAPE.equals(shape)) {
            throw Exceptions.newIOException("{0}: unknown grid shape {1}.", grid.getLocation("shape"), shape);
        }

        try {
            return SQUARE_SHAPE.equals(shape) ? new SquareGridTopology(cellWidth, columns, rows)
                                              : new IsometricGridTopology(cellWidth, cellHeight, columns, rows);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid cell size {1}x{2} or size {3}x{4}.",
                                            grid.getLocation(), cellWidth, cellHeight, columns, rows);
        }
    }

    /**
     * Sets a tile and its walk cells to the terrain of a legend entry.
     */
    private static void setTile(@NotNull StandardMapTile tile, @NotNull TerrainGrid terrain, int column, int row, int walkDivisions) {
        terrain.setBuildable(column, row, tile.isBuildable());

        for (int walkRow = row * walkDivisions; walkRow < (row + 1) * walkDivisions; walkRow++) {
            for (int walkColumn = column * walkDivisions; walkColumn < (column + 1) * walkDivisions; walkColumn++) {
                terrain.setElevation(walkColumn, walkRow, tile.getElevation());

                for (MovementLayer layer : tile.getPassableLayers()) {
                    terrain.setPassable(layer, walkColumn, walkRow, true);
                }
            }
        }
    }

    private void readStartLocations(@NotNull JsonObjectReader map, @NotNull GridTopology topology, MapModel.@NotNull Builder builder) throws IOException {
        List<?> elements = map.getArray("startLocations");

        for (int index = 0; index < elements.size(); index++) {
            JsonObjectReader element = JsonObjectReader.of(elements.get(index), map.getLocation("startLocations") + "[" + index + "]");
            int slot = requireSlot(element.getInt("slot"), element.getLocation("slot"));

            requireOnMap(element, topology);

            builder.addStartLocation(new StartLocation(slot, element.getInt("x"), element.getInt("y")));
            element.checkNoOtherFields();
        }
    }

    private void readUnits(@NotNull JsonObjectReader map, @NotNull GridTopology topology, MapModel.@NotNull Builder builder) throws IOException {
        List<?> elements = map.getArray("units");

        for (int index = 0; index < elements.size(); index++) {
            JsonObjectReader element = JsonObjectReader.of(elements.get(index), map.getLocation("units") + "[" + index + "]");
            UnitType type = this.findType(UnitType.KIND, element.getText("type"), element.getLocation("type"));
            int slot = requireSlot(element.getInt("slot"), element.getLocation("slot"));

            requireOnMap(element, topology);

            builder.addPreplacedUnit(new PreplacedUnit(type, slot, element.getInt("x"), element.getInt("y")));
            element.checkNoOtherFields();
        }
    }

    private void readResources(@NotNull JsonObjectReader map, @NotNull GridTopology topology, int neutralSlot, MapModel.@NotNull Builder builder) throws IOException {
        List<?> elements = map.getArray("resources");

        for (int index = 0; index < elements.size(); index++) {
            JsonObjectReader element = JsonObjectReader.of(elements.get(index), map.getLocation("resources") + "[" + index + "]");
            UnitType type = this.findType(UnitType.KIND, element.getText("type"), element.getLocation("type"));
            ResourceKind kind = this.findType(ResourceKind.KIND, element.getText("kind"), element.getLocation("kind"));
            int amount = element.getInt("amount");

            if (amount < 0) {
                throw Exceptions.newIOException("{0}: the amount {1} is negative.", element.getLocation("amount"), amount);
            }

            requireOnMap(element, topology);

            builder.addPreplacedUnit(new PreplacedUnit(type, neutralSlot, element.getInt("x"), element.getInt("y"), kind, amount));
            element.checkNoOtherFields();
        }
    }

    private void readSections(@NotNull JsonObjectReader map, @NotNull TerrainGrid terrain, MapModel.@NotNull Builder builder) throws IOException {
        for (String name : this.sections.getNames()) {
            JsonSectionReader reader = this.sections.findReader(name);
            Object value = map.get(name);

            if (reader != null && value != null) {
                reader.read(value, map.getLocation(name), terrain, builder, this::findType);
            }
        }
    }

    private @NotNull List<@NotNull RectangleRegion> readLocations(@NotNull JsonObjectReader map, @NotNull GridTopology topology) throws IOException {
        List<?> elements = map.getArray("locations");
        List<RectangleRegion> locations = new ArrayList<>();
        int mapWidth = topology.getWorldWidth();
        int mapHeight = topology.getWorldHeight();

        for (int index = 0; index < elements.size(); index++) {
            JsonObjectReader element = JsonObjectReader.of(elements.get(index), map.getLocation("locations") + "[" + index + "]");
            String name = element.getText("name");
            int left = element.getInt("left");
            int top = element.getInt("top");
            int right = element.getInt("right");
            int bottom = element.getInt("bottom");

            if (left < 0 || top < 0 || right < left || bottom < top || right >= mapWidth || bottom >= mapHeight) {
                throw Exceptions.newIOException("{0}: the rectangle {1},{2} to {3},{4} does not lie on the map of {5}x{6} world units.",
                                                element.getLocation(), left, top, right, bottom, mapWidth, mapHeight);
            }

            for (RectangleRegion location : locations) {
                if (location.getName().equals(name)) {
                    throw Exceptions.newIOException("{0}: the location name {1} is used twice.", element.getLocation("name"), name);
                }
            }

            locations.add(new RectangleRegion(name, left, top, right, bottom));
            element.checkNoOtherFields();
        }

        return locations;
    }

    private @NotNull List<@NotNull TriggerVariable> readVariables(@NotNull JsonObjectReader map) throws IOException {
        List<?> elements = map.getArray("variables");
        List<TriggerVariable> variables = new ArrayList<>();

        for (int index = 0; index < elements.size(); index++) {
            JsonObjectReader element = JsonObjectReader.of(elements.get(index), map.getLocation("variables") + "[" + index + "]");
            String name = element.getText("name");
            String scopeName = element.findText("scope");
            TriggerVariableScope scope = scopeName == null ? TriggerVariableScope.GAME : TriggerVariableScope.find(scopeName);

            if (scope == null) {
                throw Exceptions.newIOException("{0}: unknown scope {1}.", element.getLocation("scope"), scopeName);
            }

            for (TriggerVariable variable : variables) {
                if (variable.getName().equals(name)) {
                    throw Exceptions.newIOException("{0}: the variable name {1} is used twice.", element.getLocation("name"), name);
                }
            }

            variables.add(new TriggerVariable(name, scope, element.getInt("value", 0)));
            element.checkNoOtherFields();
        }

        return variables;
    }

    /**
     * Reads the triggers of the victory rule, then the map's own.
     */
    private @NotNull List<@NotNull Trigger> readTriggers(@NotNull JsonObjectReader map, @NotNull MapDataView data) throws IOException {
        List<?> elements = map.getArray("triggers");
        List<Trigger> triggers = new ArrayList<>(this.readVictory(map));

        for (int index = 0; index < elements.size(); index++) {
            triggers.add(this.readTrigger(JsonObjectReader.of(elements.get(index), map.getLocation("triggers") + "[" + index + "]"), data));
        }

        return triggers;
    }

    private @NotNull List<@NotNull Trigger> readVictory(@NotNull JsonObjectReader map) throws IOException {
        String victory = map.findText("victory");

        if (victory == null || victory.equals("none")) {
            return List.of();
        }

        return switch (victory) {
            case "annihilation" -> StandardTriggerUtils.createAnnihilation();
            case "elimination" -> StandardTriggerUtils.createElimination();
            default -> throw Exceptions.newIOException("{0}: unknown victory rule {1}.", map.getLocation("victory"), victory);
        };
    }

    private @NotNull Trigger readTrigger(@NotNull JsonObjectReader trigger, @NotNull MapDataView data) throws IOException {
        Trigger.Builder builder = new Trigger.Builder().setRepeating(trigger.getBoolean("repeating", false));
        Object players = trigger.get("players");

        if (ALL_PLAYERS.equals(players)) {
            builder.forAllPlayers();
        } else {
            List<?> slots = trigger.getArray("players");

            if (slots.isEmpty()) {
                throw Exceptions.newIOException("{0}: expected \"all\" or an array of player slots.", trigger.getLocation("players"));
            }

            for (int index = 0; index < slots.size(); index++) {
                String slotLocation = trigger.getLocation("players") + "[" + index + "]";

                builder.addPlayer(requireSlot(JsonObjectReader.toInt(slots.get(index), slotLocation), slotLocation));
            }
        }

        List<?> conditions = trigger.getArray("conditions");
        List<?> actions = trigger.getArray("actions");

        for (int index = 0; index < conditions.size(); index++) {
            String location = JsonObjectReader.getElementLocation(trigger.getLocation("conditions"), index);

            builder.addCondition(this.readCondition(JsonObjectReader.of(conditions.get(index), location), data));
        }

        for (int index = 0; index < actions.size(); index++) {
            String location = JsonObjectReader.getElementLocation(trigger.getLocation("actions"), index);

            builder.addAction(this.readAction(JsonObjectReader.of(actions.get(index), location), data));
        }

        trigger.checkNoOtherFields();

        return builder.build();
    }

    private @NotNull TriggerCondition readCondition(@NotNull JsonObjectReader object, @NotNull MapDataView data) throws IOException {
        JsonConditionReader reader = this.triggerTypes.findCondition(object.getText("type"));

        if (reader == null) {
            throw Exceptions.newIOException("{0}: unknown condition type {1}.", object.getLocation("type"), object.getText("type"));
        }

        TriggerCondition condition = reader.read(new JsonTriggerFieldReader(object, this::findType, this.triggerTypes, data));

        object.checkNoOtherFields();

        return condition;
    }

    private @NotNull TriggerAction readAction(@NotNull JsonObjectReader object, @NotNull MapDataView data) throws IOException {
        JsonActionReader reader = this.triggerTypes.findAction(object.getText("type"));

        if (reader == null) {
            throw Exceptions.newIOException("{0}: unknown action type {1}.", object.getLocation("type"), object.getText("type"));
        }

        TriggerAction action = reader.read(new JsonTriggerFieldReader(object, this::findType, this.triggerTypes, data));

        object.checkNoOtherFields();

        return action;
    }

    private <T extends ContentType> @NotNull T findType(@NotNull ContentKind<T> kind, @NotNull String name, @NotNull String location) throws IOException {
        ContentId id;
        T type;

        try {
            id = ContentId.parse(name);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid {1} id {2}.", location, kind, name);
        }

        try {
            type = this.schema.getTypes(kind).find(id);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: the content has no {1}.", location, kind);
        }

        if (type == null) {
            throw Exceptions.newIOException("{0}: unknown {1} {2}.", location, kind, name);
        }

        return type;
    }

    private @NotNull ContentSettings readContentSettings(@NotNull JsonObjectReader map) throws IOException {
        ContentSettings.Builder settings = new ContentSettings.Builder();
        JsonObjectReader content = map.findObject("content");
        List<?> players = map.findArray("playerContent");

        if (content != null) {
            this.readSettings(content, NO_SLOT, settings);
        }

        if (players != null) {
            for (int index = 0; index < players.size(); index++) {
                JsonObjectReader player = JsonObjectReader.of(players.get(index),
                                                              JsonObjectReader.getElementLocation(map.getLocation("playerContent"), index));
                int slot = requireSlot(player.getInt("slot"), player.getLocation("slot"));

                this.readSettings(player, slot, settings);
            }
        }

        return settings.build();
    }

    private void readSettings(@NotNull JsonObjectReader sections, int slot, ContentSettings.@NotNull Builder settings) throws IOException {
        PropertyReadContext context = this::findType;

        for (Object name : sections.getNames()) {
            String field = String.valueOf(name);

            if (slot != NO_SLOT && field.equals("slot")) {
                continue;
            }

            ContentKind<?> kind = this.schema.findKind(field);

            if (kind == null) {
                throw Exceptions.newIOException("{0}: unknown content kind.", sections.getLocation(field));
            }

            this.readKindSettings(kind, sections.getObject(field), slot, context, settings);
        }
    }

    private <T extends ContentType> void readKindSettings(@NotNull ContentKind<T> kind, @NotNull JsonObjectReader types, int slot,
                                                          @NotNull PropertyReadContext context, ContentSettings.@NotNull Builder settings) throws IOException {
        for (Object id : types.getNames()) {
            String text = String.valueOf(id);
            T type = this.findType(kind, text, types.getLocation(text));
            JsonObjectReader values = types.getObject(text);

            this.readTypeSettings(kind, type, values, slot, context, settings);
        }
    }

    private <T extends ContentType> void readTypeSettings(@NotNull ContentKind<T> kind, @NotNull T type, @NotNull JsonObjectReader values, int slot,
                                                          @NotNull PropertyReadContext context, ContentSettings.@NotNull Builder settings) throws IOException {
        for (Object name : values.getNames()) {
            String field = String.valueOf(name);
            TypeProperty<?> property = slot == NO_SLOT ? this.schema.findProperty(kind, field) : this.schema.findPlayerProperty(kind, field);

            if (property == null) {
                throw Exceptions.newIOException("{0}: unknown property.", values.getLocation(field));
            }

            readSetting(type, property, values.get(field), values.getLocation(field), slot, context, settings);
        }
    }

    private static <T extends ContentType, V> void readSetting(@NotNull T type, @NotNull TypeProperty<V> property, @Nullable Object value,
                                                               @NotNull String location, int slot, @NotNull PropertyReadContext context,
                                                               ContentSettings.@NotNull Builder settings) throws IOException {
        V read = null;

        if (value != null) {
            read = property.readJson(value, location, context);
        } else if (!property.isNullable()) {
            throw Exceptions.newIOException("{0}: expected a value, found null.", location);
        }

        if (slot == NO_SLOT) {
            settings.set(type, property, read);
        } else {
            settings.setPlayer(slot, type, property, read);
        }
    }
}
