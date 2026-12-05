package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink;
import org.fogofwarlabs.sc4j.catalog.ReleaseStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the optional services the process offers a mod's run: its Beacon.Link and the status of the engine's check for a newer SC4J release.
 * A service the run does not offer is absent; nothing of a service is opened before the mod asks it.
 */
public final class ModServices {
    /**
     * The services of a run that offers none.
     */
    public static final @NotNull ModServices NONE = new Builder().build();

    /**
     * Builds {@link ModServices} instances.
     */
    public static final class Builder {
        private @Nullable BeaconLink beaconLink;
        private @Nullable ReleaseStatus releaseStatus;

        /**
         * Creates a {@link Builder} instance without services.
         */
        public Builder() {
            this.beaconLink    = null;
            this.releaseStatus = null;
        }

        /**
         * Sets the run's Beacon.Link.
         *
         * @param beaconLink the Beacon.Link, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setBeaconLink(@Nullable BeaconLink beaconLink) {
            this.beaconLink = beaconLink;

            return this;
        }

        /**
         * Sets the run's release status.
         *
         * @param releaseStatus the release status, or {@code null} for none
         * @return this instance for chaining
         */
        public @NotNull Builder setReleaseStatus(@Nullable ReleaseStatus releaseStatus) {
            this.releaseStatus = releaseStatus;

            return this;
        }

        /**
         * Builds a {@link ModServices} instance with the services set.
         *
         * @return the created {@link ModServices} instance
         */
        public @NotNull ModServices build() {
            return new ModServices(this.beaconLink, this.releaseStatus);
        }
    }


    private final @Nullable BeaconLink beaconLink;
    private final @Nullable ReleaseStatus releaseStatus;

    /**
     * Creates a {@link ModServices} instance.
     *
     * @param beaconLink    the run's Beacon.Link, or {@code null}
     * @param releaseStatus the run's release status, or {@code null}
     */
    private ModServices(@Nullable BeaconLink beaconLink, @Nullable ReleaseStatus releaseStatus) {
        this.beaconLink    = beaconLink;
        this.releaseStatus = releaseStatus;
    }

    /**
     * Finds the run's Beacon.Link, which opens sessions of the run's mod identity at the nodes the process was given.
     *
     * @return the run's Beacon.Link, or {@code null} if the run offers none (no seed source, a test or a tool)
     */
    public @Nullable BeaconLink findBeaconLink() {
        return this.beaconLink;
    }

    /**
     * Finds the run's release status: how the running SC4J version stands against the latest SC4J release. The engine reads the latest release
     * once per run, on its own thread, when the status is first asked for; a mod shows the status and runs no check of its own.
     *
     * @return the run's release status, or {@code null} if the run offers none (a test or a tool)
     */
    public @Nullable ReleaseStatus findReleaseStatus() {
        return this.releaseStatus;
    }
}
