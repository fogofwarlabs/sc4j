package org.fogofwarlabs.sc4j.engine.content.type;

import org.jetbrains.annotations.NotNull;

/**
 * Identifies one motion profile: how a moving object accelerates, turns and is drawn. Its values are in the per-game motion profile table.
 */
public final class MotionProfile extends ContentType {
    /**
     * The kind of the motion profiles.
     */
    public static final @NotNull ContentKind<MotionProfile> KIND = new ContentKind<>("motionProfiles", MotionProfile::new);

    /**
     * Creates a {@link MotionProfile} instance.
     *
     * @param id the content id
     */
    public MotionProfile(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the motion profiles, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<MotionProfile> getKind() {
        return KIND;
    }
}
