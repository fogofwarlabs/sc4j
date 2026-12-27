package org.fogofwarlabs.sc4j.engine.client.audio;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Groups sounds under one gain. The buses of a mixer form a tree under its master bus: every bus but the master bus has a parent bus
 * ({@link #createChild()}).
 * <p>
 * A sound plays at its own gain times the gains of its bus and of every bus above it up to the master bus. Changing a gain, at once
 * ({@link #setGain}) or over a time ({@link #fadeTo}), updates the playing sounds of the bus and of the buses under it.
 */
public final class AudioBus {
    private static final float SILENT = 0.0f;
    private static final float FULL = 1.0f;

    /**
     * A sound source on a bus whose voice gains follow the bus gains, closed with its mixer.
     */
    interface Member {
        /**
         * Applies the current bus and master gains to the member's voices.
         */
        void refreshGain();

        /**
         * Closes the member and releases its voices and owned buffers. Never throws.
         */
        void close();
    }

    private final @NotNull AudioMixer mixer;
    private final @Nullable AudioBus parent;
    private final @NotNull List<AudioBus> children;
    private final @NotNull List<Member> members;
    private final AudioMixer.@NotNull Updated fadeUpdate;

    private float gain;
    private @Nullable GainFade fade;

    /**
     * Creates an {@link AudioBus} instance at gain {@code 1}.
     *
     * @param mixer  the mixer of the bus
     * @param parent the parent bus, or {@code null} for the master bus
     */
    AudioBus(@NotNull AudioMixer mixer, @Nullable AudioBus parent) {
        this.mixer    = mixer;
        this.parent   = parent;
        this.children = new ArrayList<>();
        this.members  = new ArrayList<>();

        this.fadeUpdate = this::advanceFade;

        this.gain = FULL;
        this.fade = null;

        if (parent != null) {
            parent.children.add(this);
        }
    }

    /**
     * @return {@code true} if this is the mixer's master bus, {@code false} otherwise
     */
    public boolean isMaster() {
        return this.parent == null;
    }

    /**
     * @return the bus this bus is under, or {@code null} for the master bus
     */
    public @Nullable AudioBus getParent() {
        return this.parent;
    }

    /**
     * @return the gain from {@code 0} to {@code 1}
     */
    public float getGain() {
        return this.gain;
    }

    /**
     * Sets the gain at once, ends a fade of the bus and applies the gain to the sounds of this bus and of the buses under it.
     *
     * @param gain the linear gain, clamped to {@code 0} through {@code 1}
     * @throws IllegalStateException if a device operation fails
     */
    public void setGain(float gain) {
        this.fade = null;

        this.applyGain(gain);
    }

    /**
     * @return {@code true} if a fade of the gain runs ({@link #fadeTo}), {@code false} otherwise
     */
    public boolean isFading() {
        return this.fade != null;
    }


    /**
     * Creates a bus under this bus, at gain {@code 1}.
     *
     * @return the created bus
     */
    public @NotNull AudioBus createChild() {
        return new AudioBus(this.mixer, this);
    }

    /**
     * Moves the gain linearly from its current value to a target over a time, from the mixer's next update on ({@link AudioMixer#update}). A new
     * fade or {@link #setGain} replaces a running fade.
     *
     * @param gain         the target gain, clamped to {@code 0} through {@code 1}
     * @param milliseconds the time of the fade; {@code 0} or less sets the gain at once
     * @throws IllegalStateException if a device operation fails
     */
    public void fadeTo(float gain, long milliseconds) {
        if (milliseconds <= 0) {
            this.setGain(gain);

            return;
        }

        this.fade = new GainFade(this.gain, Math.clamp(gain, SILENT, FULL), milliseconds);
        this.mixer.startUpdates(this.fadeUpdate);
    }

    /**
     * Returns the gain a sound of this bus plays at.
     *
     * @param gain the sound's own gain
     * @return {@code gain} times the gains of this bus and of every bus above it
     */
    public float mix(float gain) {
        AudioBus above = this.parent;

        return above == null ? gain * this.gain : above.mix(gain * this.gain);
    }

    /**
     * Adds a sound source whose voices follow the gains of this bus.
     *
     * @param member the source
     */
    void addMember(@NotNull Member member) {
        this.members.add(member);
    }

    /**
     * Removes a source added by {@link #addMember}.
     *
     * @param member the source
     */
    void removeMember(@NotNull Member member) {
        this.members.remove(member);
    }

    /**
     * Advances the fade of the gain.
     *
     * @param nowMilliseconds the frame clock in milliseconds
     * @return {@code true} if the fade goes on, {@code false} otherwise
     */
    private boolean advanceFade(long nowMilliseconds) {
        GainFade current = this.fade;

        if (current == null) {
            return false;
        }

        this.applyGain(current.update(nowMilliseconds));

        if (current.isDone(nowMilliseconds)) {
            this.fade = null;

            return false;
        }

        return true;
    }

    private void applyGain(float gain) {
        float clamped = Math.clamp(gain, SILENT, FULL);

        if (this.gain == clamped) {
            return;
        }

        this.gain = clamped;
        this.refreshGain();
    }

    private void refreshGain() {
        for (Member member : List.copyOf(this.members)) {
            member.refreshGain();
        }

        for (AudioBus child : this.children) {
            child.refreshGain();
        }
    }
}
