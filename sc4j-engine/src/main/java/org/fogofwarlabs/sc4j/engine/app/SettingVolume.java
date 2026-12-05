package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.audio.MusicPlayer;
import org.fogofwarlabs.sc4j.engine.client.audio.VolumeSource;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Gives the volume of settings in one value set, for example the run's settings ({@link org.fogofwarlabs.sc4j.engine.mod.ModContext#getSettings})
 * or its in-game options ({@link org.fogofwarlabs.sc4j.engine.mod.ModRun#getOptions}): an {@code integer} volume setting in percent, full while it
 * has no value, and an optional on/off switch setting that silences the volume while it is off. A mixer bus ({@link SceneClient#bindVolume}) or a
 * {@link MusicPlayer} ({@link MusicPlayer#setVolumeSource}) follows it.
 * <p>
 * The volume hears its value set only while it has listeners: the first listener starts the hearing, the last one that leaves ends it, so a volume
 * nothing follows holds no listener of the values. A change of either setting that changes the gain reaches the listeners.
 */
public final class SettingVolume implements VolumeSource {
    private static final float PERCENT = 100f;
    private static final float SILENT = 0f;
    private static final float FULL = 1f;

    private final @NotNull SettingValues values;
    private final @NotNull SettingKey<Integer> volumeKey;
    private final @Nullable SettingKey<Boolean> enabledKey;

    private final @NotNull List<@NotNull Listener> listeners;
    private final SettingValues.@NotNull Listener valuesListener;

    private float heardGain;

    /**
     * Creates a {@link SettingVolume} instance of a volume setting without on/off switch.
     *
     * @param values    the value set that holds the setting
     * @param volumeKey the key of the volume setting in percent, {@code 0} silent to {@code 100} full
     * @throws IllegalArgumentException if the value set has no setting of the key
     */
    public SettingVolume(@NotNull SettingValues values, @NotNull SettingKey<Integer> volumeKey) {
        this(values, volumeKey, null);
    }

    /**
     * Creates a {@link SettingVolume} instance.
     *
     * @param values     the value set that holds the settings
     * @param volumeKey  the key of the volume setting in percent, {@code 0} silent to {@code 100} full
     * @param enabledKey the key of the on/off switch setting that silences the volume while it is off, or {@code null} for none
     * @throws IllegalArgumentException if the value set has no setting of a key
     */
    public SettingVolume(@NotNull SettingValues values, @NotNull SettingKey<Integer> volumeKey, @Nullable SettingKey<Boolean> enabledKey) {
        if (values.getSchema().findDefinition(volumeKey) == null) {
            throw Exceptions.newIllegalArgumentException("There is no volume setting {0}.", volumeKey);
        }

        if (enabledKey != null && values.getSchema().findDefinition(enabledKey) == null) {
            throw Exceptions.newIllegalArgumentException("There is no switch setting {0}.", enabledKey);
        }

        this.values     = values;
        this.volumeKey  = volumeKey;
        this.enabledKey = enabledKey;

        this.listeners      = new ArrayList<>();
        this.valuesListener = this::hearSetting;

        this.heardGain = FULL;
    }

    /**
     * @return the value set that holds the settings
     */
    public @NotNull SettingValues getValues() {
        return this.values;
    }

    /**
     * @return the key of the volume setting in percent
     */
    public @NotNull SettingKey<Integer> getVolumeKey() {
        return this.volumeKey;
    }

    /**
     * @return the key of the on/off switch setting, or {@code null} for a volume without switch
     */
    public @Nullable SettingKey<Boolean> findEnabledKey() {
        return this.enabledKey;
    }

    /**
     * Returns the gain of the volume: {@code 0} while the switch setting is off, else the volume setting's percent of full, full while the
     * setting has no value. A switch without value is on.
     *
     * @return the gain of the volume from {@code 0} (silent) to {@code 1} (full)
     */
    @Override
    public float getGain() {
        if (this.enabledKey != null && Boolean.FALSE.equals(this.values.find(this.enabledKey))) {
            return SILENT;
        }

        Integer percent = this.values.find(this.volumeKey);

        return percent != null ? Math.clamp(percent / PERCENT, SILENT, FULL) : FULL;
    }


    /**
     * Adds a listener of the gain's changes; it hears them after the listeners added before it. The first listener starts the hearing of the
     * value set.
     *
     * @param listener the listener
     */
    @Override
    public void addListener(@NotNull Listener listener) {
        if (this.listeners.isEmpty()) {
            this.heardGain = this.getGain();
            this.values.addListener(this.valuesListener);
        }

        this.listeners.add(listener);
    }

    /**
     * Removes a listener of the gain's changes. The last listener that leaves ends the hearing of the value set.
     *
     * @param listener the listener
     */
    @Override
    public void removeListener(@NotNull Listener listener) {
        if (this.listeners.remove(listener) && this.listeners.isEmpty()) {
            this.values.removeListener(this.valuesListener);
        }
    }

    /**
     * @return the key of the volume setting and, for a volume with switch, the key of its switch setting, for example
     *         {@code "musicVolume (switch music)"}, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.enabledKey != null ? this.volumeKey + " (switch " + this.enabledKey + ")" : this.volumeKey.toString();
    }

    /**
     * Tells the listeners of a change of the volume or the switch setting that changed the gain.
     */
    private void hearSetting(@NotNull SettingKey<?> key) {
        if (!key.equals(this.volumeKey) && !key.equals(this.enabledKey)) {
            return;
        }

        float gain = this.getGain();

        if (gain == this.heardGain) {
            return;
        }

        this.heardGain = gain;

        for (Listener listener : List.copyOf(this.listeners)) {
            listener.onGainChanged(this);
        }
    }
}
