package org.fogofwarlabs.sc4j.engine.projectile;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.WeaponType;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Builds an engine-only game of one player whose projectile system keeps its own motion model: it gives no engine motion state
 * ({@link ProjectileSystem#findMotionState()} is {@code null}) and places its projectiles where the scenario says.
 */
public final class OwnMotionProjectileScenario {
    private static final int PROJECTILE_LIMIT = 4;

    /**
     * Keeps the projectiles of the game by a motion model of its own: it claims the projectile pool and gives no engine motion state.
     */
    private static final class OwnMotionProjectiles implements ProjectileSystem {
        private @Nullable EntityAllocator<Projectile> projectiles;

        private OwnMotionProjectiles() {
            this.projectiles = null;
        }

        @Override
        public int getActiveCount() {
            return this.requireProjectiles().getPool().getAllocatedCount();
        }

        @Override
        public @Nullable WeaponType findWeapon(@NotNull Projectile projectile) {
            return null;
        }

        @Override
        public @Nullable Unit findSourceUnit(@NotNull Projectile projectile) {
            return null;
        }

        @Override
        public @Nullable Player findSourcePlayer(@NotNull Projectile projectile) {
            return null;
        }

        @Override
        public @Nullable Unit findTargetUnit(@NotNull Projectile projectile) {
            return null;
        }

        @Override
        public void attach(@NotNull Game game) {
            this.projectiles = game.claimAllocator(Projectile.KIND);
        }

        @Override
        public @Nullable Projectile launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, @NotNull Unit targetUnit) {
            return null;
        }

        @Override
        public @Nullable Projectile launch(@NotNull WeaponType weapon, @NotNull Unit sourceUnit, int targetX, int targetY) {
            throw Exceptions.newUnsupportedOperationException("The projectiles fly only at units.");
        }

        @Override
        public void remove(@NotNull Projectile projectile) {
            if (this.requireProjectiles().getPool().isAllocated(projectile.getIndex())) {
                this.requireProjectiles().free(projectile);
            }
        }

        private @NotNull Projectile place(int x, int y) {
            Projectile projectile = this.requireProjectiles().allocate();

            if (projectile == null) {
                throw Exceptions.newIllegalStateException("The projectile pool is full.");
            }

            projectile.setPosition(x, y);

            return projectile;
        }

        private @NotNull EntityAllocator<Projectile> requireProjectiles() {
            EntityAllocator<Projectile> attachedProjectiles = this.projectiles;

            if (attachedProjectiles == null) {
                throw Exceptions.newIllegalStateException("The projectile system is not attached.");
            }

            return attachedProjectiles;
        }
    }

    private final @NotNull OwnMotionProjectiles projectiles;
    private final @NotNull Game game;

    /**
     * Creates an {@link OwnMotionProjectileScenario} instance with a game without projectiles.
     */
    public OwnMotionProjectileScenario() {
        this.projectiles = new OwnMotionProjectiles();

        GameDefinition.Builder builder = new GameDefinition.Builder().setPoolCapacity(Projectile.KIND, PROJECTILE_LIMIT)
                                                                     .useSystem(ProjectileSystem.KEY, context -> this.projectiles);
        GameSetup setup = new GameSetup.Builder(new MapReference("empty", 0L, new byte[0]))
                .addPlayer(new PlayerSlot(0, ControllerKind.HUMAN, Team.NONE, 0, null))
                .build();

        this.game = Game.create(builder.build(), setup);
    }

    /**
     * @return the game
     */
    public @NotNull Game getGame() {
        return this.game;
    }

    /**
     * Places a projectile of the game's projectile system at a position.
     *
     * @param x the x coordinate of the position
     * @param y the y coordinate of the position
     * @return the projectile
     */
    public @NotNull Projectile placeProjectile(int x, int y) {
        return this.projectiles.place(x, y);
    }
}
