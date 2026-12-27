package org.fogofwarlabs.sc4j.engine.app;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.camera.ContinuousScrollRate;
import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.manifest.settings.EngineSettings;
import org.fogofwarlabs.sc4j.manifest.settings.SettingKey;
import org.fogofwarlabs.sc4j.manifest.settings.value.SettingValues;
import org.jetbrains.annotations.NotNull;

/**
 * Makes the speeds of a {@link ContinuousScrollRate} follow a scroll speed setting in one value set, for example the scroll speed of the
 * run's engine settings ({@link EngineSettings#SCROLL_SPEED}, {@link ModContext#getSettings}): the key and edge speeds are the rate's defaults
 * ({@link ContinuousScrollRate#DEFAULT_KEY_SPEED}, {@link ContinuousScrollRate#DEFAULT_EDGE_SPEED}) times the setting in percent, the defaults
 * while the setting has no value. The binding sets them when it is created and at every change of the setting until it is closed; a value
 * that is not positive leaves them as they are.
 */
public final class ScrollSpeedBinding implements AutoCloseable {
    private static final float PERCENT = 100f;
    private static final float DEFAULT_SCALE = 1f;

    private final @NotNull SettingValues values;
    private final @NotNull SettingKey<Integer> speedKey;
    private final @NotNull ContinuousScrollRate rate;

    private final SettingValues.@NotNull Listener listener;

    /**
     * Creates a {@link ScrollSpeedBinding} instance and sets the rate's speeds from the setting.
     *
     * @param values   the value set that holds the setting
     * @param speedKey the key of the scroll speed setting in percent of the rate's defaults
     * @param rate     the rate whose speeds follow the setting
     * @throws IllegalArgumentException if the value set has no setting of the key
     */
    public ScrollSpeedBinding(@NotNull SettingValues values, @NotNull SettingKey<Integer> speedKey, @NotNull ContinuousScrollRate rate) {
        if (values.getSchema().findDefinition(speedKey) == null) {
            throw Exceptions.newIllegalArgumentException("There is no scroll speed setting {0}.", speedKey);
        }

        this.values   = values;
        this.speedKey = speedKey;
        this.rate     = rate;

        this.listener = this::hearSetting;

        this.apply();
        this.values.addListener(this.listener);
    }

    /**
     * @return the value set that holds the setting
     */
    public @NotNull SettingValues getValues() {
        return this.values;
    }

    /**
     * @return the key of the scroll speed setting in percent of the rate's defaults
     */
    public @NotNull SettingKey<Integer> getSpeedKey() {
        return this.speedKey;
    }

    /**
     * @return the rate whose speeds follow the setting
     */
    public @NotNull ContinuousScrollRate getRate() {
        return this.rate;
    }


    private void hearSetting(@NotNull SettingKey<?> key) {
        if (key.equals(this.speedKey)) {
            this.apply();
        }
    }

    private void apply() {
        Integer percent = this.values.find(this.speedKey);
        float scale = percent != null ? percent / PERCENT : DEFAULT_SCALE;

        if (!(scale > 0)) {
            return;
        }

        this.rate.setKeySpeed(ContinuousScrollRate.DEFAULT_KEY_SPEED * scale);
        this.rate.setEdgeSpeed(ContinuousScrollRate.DEFAULT_EDGE_SPEED * scale);
    }

    /**
     * Disposes resources: stops following the setting. The rate keeps its speeds.
     */
    @Override
    public void close() {
        this.values.removeListener(this.listener);
    }
}
