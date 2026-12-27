package org.fogofwarlabs.sc4j.engine.client.world.particle;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.client.render.BlendMode;
import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.ResourceLoader;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Picture;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackPaletteUtils;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackPictureUtils;
import org.fogofwarlabs.sc4j.engine.resource.pack.PackSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Reads the particle styles of an engine standard data pack ({@link ParticleStyle#RESOURCE_TYPE}) from JSON definitions. A mod adds the type to
 * its pack right after opening it:
 * {@snippet lang = "java":
 * pack.addType(ParticleStyle.RESOURCE_TYPE, ParticleStyleLoader.SECTION, new ParticleStyleLoader());
 *}
 * The section {@value #SECTION} of {@code pack.json} then maps style ids to definition files ({@code "particles": {"sparks": "effects/sparks.json"}}).
 * <p>
 * A definition has the values of {@link ParticleStyle.Builder} by name, in the same units; an absent field keeps the builder's value, other
 * fields are ignored:
 * {@snippet lang = "json":
 * {
 *   "capacity": 24, "burst": 12, "rate": 0, "distanceRate": 0, "duration": 0.5,
 *   "shape": {"type": "circle", "radius": 6, "edge": true},
 *   "life": [0.2, 0.5], "speed": [40, 120], "rise": [30, 80], "angle": [0, 360], "spin": [0, 90], "size": [4, 8], "growth": [0.5, 1],
 *   "colors": [[0, "#FFF0A0"], [60, "#C0FF8020"], [100, "#00401000"]],
 *   "growthCurve": [[0, 0], [0.3, 0.8], [1, 1]],
 *   "forces": [{"type": "acceleration", "accelerationHeight": -200}, {"type": "drag", "groundRate": 2, "heightRate": 1}],
 *   "ceiling": {"largestRise": 48, "fadeShare": 0.25}, "groundKilling": true,
 *   "sheet": {"image": "sparks.png", "columns": 4, "rows": 2}, "frameCycles": 1,
 *   "blendMode": "additive", "stretch": 0.05, "drawOrder": 1,
 *   "deathBursts": [{"style": "embers.json", "count": 2}]
 * }
 *}
 * <ul>
 *     <li>{@code life}, {@code speed}, {@code rise}, {@code angle}, {@code spin}, {@code size} and {@code growth} are ranges, the smaller value
 *     first.</li>
 *     <li>{@code shape} is a {@code point} ({@code direction}, by default {@code 0}, and {@code arc}, by default {@code 360}), a {@code circle}
 *     ({@code radius}, and {@code edge}, by default {@code false}) or a {@code rectangle} ({@code width}, {@code height}).</li>
 *     <li>{@code colors} are the keyframes of the colour ramp: a share of the life in percent and a colour, {@code "#RRGGBB"} or
 *     {@code "#AARRGGBB"}.</li>
 *     <li>{@code growthCurve} is {@code "linear"}, {@code "ease_out"} or keyframes of a share of the life, {@code 0} to {@code 1}, and a
 *     value.</li>
 *     <li>{@code forces} run in their order: {@code acceleration} ({@code accelerationX}, {@code accelerationY}, {@code accelerationHeight}) and
 *     {@code drag} ({@code groundRate}, {@code heightRate}), each value {@code 0} by default.</li>
 *     <li>{@code sheet} names its PNG picture relative to the definition's folder, with its frames across and down, {@code 1} by default.</li>
 *     <li>{@code blendMode} is {@code alpha_coverage}, {@code alpha}, {@code additive}, {@code premultiplied}, {@code multiply} or
 *     {@code replace}.</li>
 *     <li>{@code deathBursts} name the definition files of their styles relative to the definition's folder.</li>
 * </ul>
 * A subclass reads the shapes and forces of a game by type names of its own ({@link #readShape}, {@link #readForce}).
 * <p>
 * The loader keeps nothing: every load creates a style with a sheet of its own.
 */
public class ParticleStyleLoader implements ResourceLoader<ParticleStyle> {
    /**
     * The manifest section of the particle styles.
     */
    public static final @NotNull String SECTION = "particles";

    private static final @NotNull String CAPACITY_FIELD = "capacity";
    private static final @NotNull String RATE_FIELD = "rate";
    private static final @NotNull String DISTANCE_RATE_FIELD = "distanceRate";
    private static final @NotNull String BURST_FIELD = "burst";
    private static final @NotNull String DURATION_FIELD = "duration";
    private static final @NotNull String SHAPE_FIELD = "shape";

    private static final @NotNull String LIFE_FIELD = "life";
    private static final @NotNull String SPEED_FIELD = "speed";
    private static final @NotNull String RISE_FIELD = "rise";
    private static final @NotNull String ANGLE_FIELD = "angle";
    private static final @NotNull String SPIN_FIELD = "spin";
    private static final @NotNull String SIZE_FIELD = "size";
    private static final @NotNull String GROWTH_FIELD = "growth";

    private static final @NotNull String COLORS_FIELD = "colors";
    private static final @NotNull String GROWTH_CURVE_FIELD = "growthCurve";
    private static final @NotNull String FORCES_FIELD = "forces";
    private static final @NotNull String CEILING_FIELD = "ceiling";
    private static final @NotNull String LARGEST_RISE_FIELD = "largestRise";
    private static final @NotNull String FADE_SHARE_FIELD = "fadeShare";
    private static final @NotNull String GROUND_KILLING_FIELD = "groundKilling";

    private static final @NotNull String SHEET_FIELD = "sheet";
    private static final @NotNull String IMAGE_FIELD = "image";
    private static final @NotNull String COLUMNS_FIELD = "columns";
    private static final @NotNull String ROWS_FIELD = "rows";
    private static final @NotNull String FRAME_CYCLES_FIELD = "frameCycles";
    private static final @NotNull String BLEND_MODE_FIELD = "blendMode";
    private static final @NotNull String STRETCH_FIELD = "stretch";
    private static final @NotNull String DRAW_ORDER_FIELD = "drawOrder";

    private static final @NotNull String DEATH_BURSTS_FIELD = "deathBursts";
    private static final @NotNull String STYLE_FIELD = "style";
    private static final @NotNull String COUNT_FIELD = "count";

    private static final @NotNull String TYPE_FIELD = "type";

    private static final @NotNull String POINT_SHAPE = "point";
    private static final @NotNull String DIRECTION_FIELD = "direction";
    private static final @NotNull String ARC_FIELD = "arc";
    private static final @NotNull String CIRCLE_SHAPE = "circle";
    private static final @NotNull String RADIUS_FIELD = "radius";
    private static final @NotNull String EDGE_FIELD = "edge";
    private static final @NotNull String RECTANGLE_SHAPE = "rectangle";
    private static final @NotNull String WIDTH_FIELD = "width";
    private static final @NotNull String HEIGHT_FIELD = "height";

    private static final @NotNull String ACCELERATION_FORCE = "acceleration";
    private static final @NotNull String ACCELERATION_X_FIELD = "accelerationX";
    private static final @NotNull String ACCELERATION_Y_FIELD = "accelerationY";
    private static final @NotNull String ACCELERATION_HEIGHT_FIELD = "accelerationHeight";
    private static final @NotNull String DRAG_FORCE = "drag";
    private static final @NotNull String GROUND_RATE_FIELD = "groundRate";
    private static final @NotNull String HEIGHT_RATE_FIELD = "heightRate";

    private static final @NotNull String LINEAR_CURVE = "linear";
    private static final @NotNull String EASE_OUT_CURVE = "ease_out";

    private static final int PAIR_LENGTH = 2;
    private static final int ALPHA_BITS = 8;

    /**
     * Receives the two values of a range.
     */
    @FunctionalInterface
    private interface RangeSetter {
        void set(float smallest, float largest);
    }

    private static void readRange(@NotNull JsonObjectReader definition, @NotNull String name, @NotNull RangeSetter setter) throws IOException {
        if (definition.has(name)) {
            String location = definition.getLocation(name);
            List<?> range = readPair(definition.get(name), location);

            setter.set(JsonObjectReader.toFloat(range.get(0), JsonObjectReader.getElementLocation(location, 0)),
                       JsonObjectReader.toFloat(range.get(1), JsonObjectReader.getElementLocation(location, 1)));
        }
    }

    private static @NotNull List<?> readPair(@Nullable Object value, @NotNull String location) throws IOException {
        List<?> pair = JsonObjectReader.toArray(value, location);

        if (pair.size() != PAIR_LENGTH) {
            throw Exceptions.newIOException("{0}: expected two values, found {1}.", location, pair.size());
        }

        return pair;
    }

    private static @NotNull ColorRamp readColors(@NotNull JsonObjectReader definition) throws IOException {
        String location = definition.getLocation(COLORS_FIELD);
        List<?> keyframes = definition.getArray(COLORS_FIELD);
        int[] values = new int[keyframes.size() * PAIR_LENGTH];

        for (int index = 0; index < keyframes.size(); index++) {
            String keyframeLocation = JsonObjectReader.getElementLocation(location, index);
            List<?> keyframe = readPair(keyframes.get(index), keyframeLocation);
            String colorLocation = JsonObjectReader.getElementLocation(keyframeLocation, 1);
            int color = PackPaletteUtils.parseColor(JsonObjectReader.toText(keyframe.get(1), colorLocation), colorLocation);

            values[index * PAIR_LENGTH]     = JsonObjectReader.toInt(keyframe.get(0), JsonObjectReader.getElementLocation(keyframeLocation, 0));
            values[index * PAIR_LENGTH + 1] = Integer.rotateLeft(color, ALPHA_BITS);
        }

        try {
            return ColorRamp.of(values);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid colour ramp: {1}", location, exception.getMessage());
        }
    }

    private static @NotNull LifeCurve readGrowthCurve(@NotNull JsonObjectReader definition) throws IOException {
        String location = definition.getLocation(GROWTH_CURVE_FIELD);

        if (definition.get(GROWTH_CURVE_FIELD) instanceof String name) {
            return switch (name) {
                case LINEAR_CURVE -> LifeCurve.LINEAR;
                case EASE_OUT_CURVE -> LifeCurve.EASE_OUT;
                default -> throw Exceptions.newIOException("{0}: unknown growth curve {1}; expected linear, ease_out or keyframes.", location, name);
            };
        }

        List<?> keyframes = definition.getArray(GROWTH_CURVE_FIELD);
        float[] values = new float[keyframes.size() * PAIR_LENGTH];

        for (int index = 0; index < keyframes.size(); index++) {
            String keyframeLocation = JsonObjectReader.getElementLocation(location, index);
            List<?> keyframe = readPair(keyframes.get(index), keyframeLocation);

            for (int part = 0; part < PAIR_LENGTH; part++) {
                values[index * PAIR_LENGTH + part] = JsonObjectReader.toFloat(keyframe.get(part),
                                                                              JsonObjectReader.getElementLocation(keyframeLocation, part));
            }
        }

        try {
            return LifeCurve.of(values);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid growth curve: {1}", location, exception.getMessage());
        }
    }

    private static @NotNull ParticleSheet readSheet(@NotNull ResourceFiles files, @NotNull String path,
                                                    @NotNull JsonObjectReader sheet) throws IOException {
        Picture picture = PackPictureUtils.read(files, PackSource.resolveSibling(path, sheet.getText(IMAGE_FIELD)));

        try {
            return new ParticleSheet(picture, sheet.getInt(COLUMNS_FIELD, 1), sheet.getInt(ROWS_FIELD, 1));
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid particle sheet: {1}", sheet.getLocation(), exception.getMessage());
        }
    }

    private static @NotNull BlendMode readBlendMode(@NotNull JsonObjectReader definition) throws IOException {
        String name = definition.getText(BLEND_MODE_FIELD);

        return switch (name) {
            case "alpha_coverage" -> BlendMode.ALPHA_COVERAGE;
            case "alpha" -> BlendMode.ALPHA;
            case "additive" -> BlendMode.ADDITIVE;
            case "premultiplied" -> BlendMode.PREMULTIPLIED;
            case "multiply" -> BlendMode.MULTIPLY;
            case "replace" -> BlendMode.REPLACE;
            default -> throw Exceptions.newIOException("{0}: unknown blend mode {1}; expected alpha_coverage, alpha, additive, premultiplied, " +
                                                       "multiply or replace.", definition.getLocation(BLEND_MODE_FIELD), name);
        };
    }

    private static void readBirth(@NotNull JsonObjectReader definition, @NotNull ParticleStyle.Builder style) throws IOException {
        readRange(definition, LIFE_FIELD, style::setLife);
        readRange(definition, SPEED_FIELD, style::setSpeed);
        readRange(definition, RISE_FIELD, style::setRise);
        readRange(definition, ANGLE_FIELD, style::setAngle);
        readRange(definition, SPIN_FIELD, style::setSpin);
        readRange(definition, SIZE_FIELD, style::setSize);
        readRange(definition, GROWTH_FIELD, style::setGrowth);
    }

    private static void readLook(@NotNull ResourceFiles files, @NotNull String path, @NotNull JsonObjectReader definition,
                                 @NotNull ParticleStyle.Builder style) throws IOException {
        if (definition.has(SHEET_FIELD)) {
            style.setSheet(readSheet(files, path, definition.getObject(SHEET_FIELD)));
        }

        if (definition.has(FRAME_CYCLES_FIELD)) {
            style.setFrameCycles(definition.getFloat(FRAME_CYCLES_FIELD));
        }

        if (definition.has(BLEND_MODE_FIELD)) {
            style.setBlendMode(readBlendMode(definition));
        }

        if (definition.has(STRETCH_FIELD)) {
            style.setStretch(definition.getFloat(STRETCH_FIELD));
        }

        if (definition.has(DRAW_ORDER_FIELD)) {
            style.setDrawOrder(definition.getInt(DRAW_ORDER_FIELD));
        }
    }


    /**
     * Creates a {@link ParticleStyleLoader} instance.
     */
    public ParticleStyleLoader() {
    }


    /**
     * Reads one resource.
     * <p>
     * Reads the style definition with the pictures and the death burst styles it names.
     *
     * @param files the files of the provider
     * @param path  the path of the resource's file
     * @return the resource, an immutable model object
     * @throws IOException if the file cannot be read or is not a resource of the format
     */
    @Override
    public @NotNull ParticleStyle load(@NotNull ResourceFiles files, @NotNull String path) throws IOException {
        return this.readStyle(files, path, new ArrayDeque<>());
    }

    /**
     * Reads the shape of a style definition by its {@code type}.
     *
     * @param shape the reader of the shape object
     * @return the shape
     * @throws IOException if the type is unknown or a field is invalid
     */
    protected @NotNull EmitterShape readShape(@NotNull JsonObjectReader shape) throws IOException {
        String type = shape.getText(TYPE_FIELD);

        return switch (type) {
            case POINT_SHAPE -> new PointShape(shape.getFloat(DIRECTION_FIELD, PointShape.ALL_DIRECTIONS.getDirection()),
                                               shape.getFloat(ARC_FIELD, PointShape.ALL_DIRECTIONS.getArc()));
            case CIRCLE_SHAPE -> new CircleShape(shape.getFloat(RADIUS_FIELD), shape.getBoolean(EDGE_FIELD, false));
            case RECTANGLE_SHAPE -> new RectangleShape(shape.getFloat(WIDTH_FIELD), shape.getFloat(HEIGHT_FIELD));
            default -> throw Exceptions.newIOException("{0}: unknown shape {1}.", shape.getLocation(TYPE_FIELD), type);
        };
    }

    /**
     * Reads one force of a style definition by its {@code type}.
     *
     * @param force the reader of the force object
     * @return the force
     * @throws IOException if the type is unknown or a field is invalid
     */
    protected @NotNull ParticleForce readForce(@NotNull JsonObjectReader force) throws IOException {
        String type = force.getText(TYPE_FIELD);

        return switch (type) {
            case ACCELERATION_FORCE -> new AccelerationForce(force.getFloat(ACCELERATION_X_FIELD, 0), force.getFloat(ACCELERATION_Y_FIELD, 0),
                                                             force.getFloat(ACCELERATION_HEIGHT_FIELD, 0));
            case DRAG_FORCE -> new DragForce(force.getFloat(GROUND_RATE_FIELD, 0), force.getFloat(HEIGHT_RATE_FIELD, 0));
            default -> throw Exceptions.newIOException("{0}: unknown force {1}.", force.getLocation(TYPE_FIELD), type);
        };
    }

    /**
     * Reads a style definition.
     *
     * @param files  the files of the provider
     * @param path   the path of the definition
     * @param opened the paths of the definitions whose death bursts lead to this one
     */
    private @NotNull ParticleStyle readStyle(@NotNull ResourceFiles files, @NotNull String path,
                                             @NotNull Deque<@NotNull String> opened) throws IOException {
        if (opened.contains(path)) {
            throw Exceptions.newIOException("{0}: the death bursts of the particle style lead back to it.", path);
        }

        JsonObjectReader definition = JsonObjectReader.parse(files.read(path), path);
        ParticleStyle.Builder style = new ParticleStyle.Builder();

        this.readEmission(definition, style);
        readBirth(definition, style);
        this.readLife(definition, style);
        readLook(files, path, definition, style);

        opened.addLast(path);
        this.readDeathBursts(files, path, definition, opened, style);
        opened.removeLast();

        try {
            return style.build();
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: invalid particle style: {1}", path, exception.getMessage());
        }
    }

    private void readEmission(@NotNull JsonObjectReader definition, @NotNull ParticleStyle.Builder style) throws IOException {
        if (definition.has(CAPACITY_FIELD)) {
            style.setCapacity(definition.getInt(CAPACITY_FIELD));
        }

        if (definition.has(RATE_FIELD)) {
            style.setRate(definition.getFloat(RATE_FIELD));
        }

        if (definition.has(DISTANCE_RATE_FIELD)) {
            style.setDistanceRate(definition.getFloat(DISTANCE_RATE_FIELD));
        }

        if (definition.has(BURST_FIELD)) {
            style.setBurst(definition.getInt(BURST_FIELD));
        }

        if (definition.has(DURATION_FIELD)) {
            style.setDuration(definition.getFloat(DURATION_FIELD));
        }

        if (definition.has(SHAPE_FIELD)) {
            style.setShape(this.readShape(definition.getObject(SHAPE_FIELD)));
        }
    }

    private void readLife(@NotNull JsonObjectReader definition, @NotNull ParticleStyle.Builder style) throws IOException {
        if (definition.has(COLORS_FIELD)) {
            style.setColors(readColors(definition));
        }

        if (definition.has(GROWTH_CURVE_FIELD)) {
            style.setGrowthCurve(readGrowthCurve(definition));
        }

        List<?> forces = definition.getArray(FORCES_FIELD);

        for (int index = 0; index < forces.size(); index++) {
            String location = JsonObjectReader.getElementLocation(definition.getLocation(FORCES_FIELD), index);

            style.addForce(this.readForce(JsonObjectReader.of(forces.get(index), location)));
        }

        if (definition.has(CEILING_FIELD)) {
            JsonObjectReader ceiling = definition.getObject(CEILING_FIELD);

            style.setCeiling(ceiling.getFloat(LARGEST_RISE_FIELD), ceiling.getFloat(FADE_SHARE_FIELD, 0));
        }

        if (definition.has(GROUND_KILLING_FIELD)) {
            style.setGroundKilling(definition.getBoolean(GROUND_KILLING_FIELD));
        }
    }

    private void readDeathBursts(@NotNull ResourceFiles files, @NotNull String path, @NotNull JsonObjectReader definition,
                                 @NotNull Deque<@NotNull String> opened, @NotNull ParticleStyle.Builder style) throws IOException {
        List<?> deathBursts = definition.getArray(DEATH_BURSTS_FIELD);

        for (int index = 0; index < deathBursts.size(); index++) {
            String location = JsonObjectReader.getElementLocation(definition.getLocation(DEATH_BURSTS_FIELD), index);
            JsonObjectReader deathBurst = JsonObjectReader.of(deathBursts.get(index), location);
            String burstPath = PackSource.resolveSibling(path, deathBurst.getText(STYLE_FIELD));

            style.addDeathBurst(this.readStyle(files, burstPath, opened), deathBurst.getInt(COUNT_FIELD));
        }
    }
}
