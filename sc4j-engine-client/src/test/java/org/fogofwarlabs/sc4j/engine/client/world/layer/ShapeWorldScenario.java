package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.view.StandardGameView;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.WeaponProperties;
import org.fogofwarlabs.sc4j.engine.content.type.*;
import org.fogofwarlabs.sc4j.engine.content.value.CollisionShape;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.visibility.VisibilitySystem;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;

/**
 * Creates a game of the skirmish content on an open map, with an air unit type and a weapon that launches projectiles, and its view, for layers
 * that draw on a {@link RecordingCanvas} through a viewport over the map at zoom {@code 1}.
 * <p>
 * The players are one player without faction at {@link #OWNER_SLOT} and a neutral player at {@link #NEUTRAL_SLOT}. The view has no local player,
 * or the owner as its local player, who sees what the sight of its units reaches ({@link #updateSight}).
 */
public final class ShapeWorldScenario {
    /**
     * The slot index of the player who owns the fighting units and structures.
     */
    public static final int OWNER_SLOT = 0;
    /**
     * The slot index of the neutral player.
     */
    public static final int NEUTRAL_SLOT = 1;

    private static final int MAP_TILES = 16;
    private static final int MAP_SIZE = MAP_TILES * SkirmishScenario.TILE_SIZE;

    private static final int FLYER_EXTENT = 8;
    private static final int FLYER_HIT_POINTS = 40;
    private static final int DART_SPEED = 512;
    private static final int DART_TURN_RATE = 127;

    private final @NotNull SkirmishScenario scenario;
    private final @NotNull UnitType flyer;
    private final @NotNull WeaponType dart;

    private final @NotNull Game game;
    private final @NotNull GameView view;

    private final @NotNull RecordingCanvas canvas;
    private final @NotNull ViewTransform viewport;

    /**
     * Creates a {@link ShapeWorldScenario} instance with a new game without units and a view without a local player.
     */
    public ShapeWorldScenario() {
        this(false);
    }

    /**
     * Creates a {@link ShapeWorldScenario} instance with a new game without units.
     *
     * @param ownerLocal whether the owner is the view's local player
     */
    public ShapeWorldScenario(boolean ownerLocal) {
        SkirmishScenario skirmish = new SkirmishScenario();
        UnitType flyerType = new UnitType(ContentId.of("test", "flyer"));
        WeaponType dartType = new WeaponType(ContentId.of("test", "dart"));
        MotionProfile dartFlight = new MotionProfile(ContentId.of("test", "dart-flight"));
        GameDefinition.Builder builder = skirmish.createDefinition(SkirmishScenario.createOpenMap(MAP_TILES, MAP_TILES));

        builder.getContent().register(dartFlight, new TypeDefinition.Builder<>(MotionProfile.KIND).set(MotionProperties.TOP_SPEED, DART_SPEED)
                                                                                                  .set(MotionProperties.ACCELERATION, DART_SPEED)
                                                                                                  .set(MotionProperties.TURN_RATE, DART_TURN_RATE)
                                                                                                  .build());
        builder.getContent().register(dartType, new TypeDefinition.Builder<>(WeaponType.KIND).set(WeaponProperties.PROJECTILE, dartFlight)
                                                                                             .build());
        builder.getContent().register(flyerType, new TypeDefinition.Builder<>(UnitType.KIND).set(UnitProperties.HIT_POINTS, FLYER_HIT_POINTS)
                                                                                            .set(UnitProperties.COLLISION, CollisionShape.box(FLYER_EXTENT))
                                                                                            .set(UnitProperties.MOVEMENT_LAYER, MovementLayer.AIR)
                                                                                            .build());

        GameSetup setup = new GameSetup.Builder(new MapReference("open", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(OWNER_SLOT, ControllerKind.HUMAN, Team.NONE, OWNER_SLOT, null))
                .addPlayer(new PlayerSlot(NEUTRAL_SLOT, ControllerKind.NEUTRAL, Team.NONE, NEUTRAL_SLOT, null))
                .build();
        Game created = Game.create(builder.build(), setup);

        this.scenario = skirmish;
        this.flyer    = flyerType;
        this.dart     = dartType;

        this.game = created;
        this.view = new StandardGameView.Builder(created).setLocalPlayer(ownerLocal ? created.getPlayer(OWNER_SLOT) : null).build();

        this.canvas   = new RecordingCanvas(MAP_SIZE, MAP_SIZE);
        this.viewport = new ViewTransform(new SquareProjection());

        this.viewport.set(MAP_SIZE, MAP_SIZE, 0, 0, 1);
    }

    /**
     * @return the skirmish content
     */
    public @NotNull SkirmishScenario getScenario() {
        return this.scenario;
    }

    /**
     * @return the unit type on the air layer
     */
    public @NotNull UnitType getFlyer() {
        return this.flyer;
    }

    /**
     * @return the weapon whose attacks launch projectiles
     */
    public @NotNull WeaponType getDart() {
        return this.dart;
    }

    /**
     * @return the game
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * @return the view of the game
     */
    public @NotNull GameView getView() {
        return this.view;
    }

    /**
     * @return the canvas the layers draw on
     */
    public @NotNull RecordingCanvas getCanvas() {
        return this.canvas;
    }

    /**
     * @return the viewport over the whole map at zoom {@code 1}, where screen positions equal world positions
     */
    public @NotNull ViewTransform getViewport() {
        return this.viewport;
    }


    /**
     * Spawns a complete unit of a player at the free position nearest to a point.
     *
     * @param slot the slot index of the owner
     * @param type the unit type
     * @param x    the x coordinate of the point
     * @param y    the y coordinate of the point
     * @return the spawned unit
     */
    public @NotNull Unit spawnUnit(int slot, @NotNull UnitType type, int x, int y) {
        Unit unit = SkirmishScenario.spawnUnit(this.game, this.game.getPlayer(slot), type, x, y);

        Assertions.assertNotNull(unit, "the spawned unit");

        return unit;
    }

    /**
     * Updates the sight a unit gives its owner at its position.
     *
     * @param unit the unit
     */
    public void updateSight(@NotNull Unit unit) {
        this.game.getSystem(VisibilitySystem.KEY).updateSight(unit);
    }
}
