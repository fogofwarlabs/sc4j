package org.fogofwarlabs.sc4j.engine.animation.system;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.MotionProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.MotionProfile;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.Projectile;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.projectile.ProjectileSystem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Binds the projectiles to the animation system, the engine default: a projectile shows the visual of its motion profile
 * ({@link MotionProperties#VISUAL}) and plays {@link AnimationKind#IDLE}. A projectile has no visual if its projectile system has no motion
 * state ({@link ProjectileSystem#findMotionState()}).
 */
public final class ProjectileVisualBinding implements VisualBinding<Projectile> {
    private @Nullable TypeTable<MotionProfile> motionProfiles;
    private @Nullable ProjectileSystem projectiles;

    /**
     * Creates a {@link ProjectileVisualBinding} instance. It binds nothing until it is attached.
     */
    public ProjectileVisualBinding() {
        this.motionProfiles = null;
        this.projectiles    = null;
    }

    /**
     * @return the entity kind the binding animates, {@link Projectile#KIND}
     */
    @Override
    public @NotNull EntityKind<Projectile> getKind() {
        return Projectile.KIND;
    }


    /**
     * Resolves what the binding uses from the game. Called once when the animation system is attached.
     * <p>
     * Takes the motion profile table and the projectile system.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
        this.motionProfiles = game.getContent().getTable(MotionProfile.KIND);
        this.projectiles    = game.getSystem(ProjectileSystem.KEY);
    }

    /**
     * Selects what an entity shows: its visual type, usually the one its type names, and the animation it plays. The selection comes reset (no
     * visual type, no animation kind, no restart); an entity left without visual type shows nothing and plays no animation.
     * <p>
     * Selects the visual of {@link #findVisualType} and {@link AnimationKind#IDLE}.
     *
     * @param projectile the allocated or retired projectile
     * @param selection  receives the visual type and the animation kind
     * @throws IllegalStateException if the binding is not attached
     */
    @Override
    public void bind(@NotNull Projectile projectile, @NotNull VisualSelection selection) {
        VisualType visual = this.findVisualType(projectile);

        if (visual == null) {
            return;
        }

        selection.setVisualType(visual);
        selection.setAnimationKind(AnimationKind.IDLE);
    }

    /**
     * Finds the visual type a projectile shows: the visual of its motion profile.
     *
     * @param projectile the allocated or retired projectile
     * @return the visual type, or {@code null} for a projectile without motion profile, visual or motion state
     * @throws IllegalStateException if the binding is not attached
     */
    public @Nullable VisualType findVisualType(@NotNull Projectile projectile) {
        TypeTable<MotionProfile> attachedMotionProfiles = this.motionProfiles;
        ProjectileSystem attachedProjectiles = this.projectiles;

        if (attachedMotionProfiles == null || attachedProjectiles == null) {
            throw Exceptions.newIllegalStateException("The projectile visual binding is not attached.");
        }

        MotionState motion = attachedProjectiles.findMotionState();

        if (motion == null) {
            return null;
        }

        MotionProfile motionProfile = motion.findMotionProfile(projectile);

        return motionProfile != null ? attachedMotionProfiles.get(MotionProperties.VISUAL, motionProfile) : null;
    }
}
