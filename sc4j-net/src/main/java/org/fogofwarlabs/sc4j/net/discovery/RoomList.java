package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the room list of a room screen over any {@link RoomDirectory}: the rooms of the last complete search, the joinable ones first and the
 * rooms of another version or content of the mod after them, while the next search runs. On a local network the directory is a
 * {@link LanRoomDirectory}, over an overlay the network's own directory; a screen shows the list the same way on every network.
 * <p>
 * The directory's owner polls the directory, which carries the searches out; {@link #update()} takes the rooms of a search as soon as it is
 * complete and starts the next one once the search interval passed since the last search started ({@link #getSearchIntervalMillis()}, none by
 * default), so the list follows the network without a refresh and without asking it more often than the interval allows. While a search runs,
 * a room whose host tells the search that it withdrew the room leaves the list at once ({@link RoomSearch#isWithdrawn}), so a screen shows
 * {@link #getRooms()} after every update. It is not thread-safe.
 *
 * @param <A> the type of the network's addresses
 */
public final class RoomList<A> {
    private final @NotNull RoomDirectory<A> directory;
    private final @NotNull NetworkClock clock;

    private final long searchIntervalMillis;

    private @Nullable RoomSearch<A> search;
    private long searchStartMillis;

    private @NotNull List<@NotNull FoundRoom<A>> rooms;
    private boolean failed;

    /**
     * Creates a {@link RoomList} instance without rooms and without a search interval, and starts its first search: each search starts as soon
     * as the one before it is complete.
     *
     * @param directory the room directory, which the list neither polls nor closes
     * @throws IllegalStateException if the directory is closed
     */
    public RoomList(@NotNull RoomDirectory<A> directory) {
        this(directory, NetworkClock.SYSTEM, 0L);
    }

    /**
     * Creates a {@link RoomList} instance without rooms and starts its first search.
     *
     * @param directory            the room directory, which the list neither polls nor closes
     * @param clock                the clock of the search interval
     * @param searchIntervalMillis the least time between the starts of two searches in milliseconds, {@code 0} or more
     * @throws IllegalArgumentException if the search interval is negative
     * @throws IllegalStateException    if the directory is closed
     */
    public RoomList(@NotNull RoomDirectory<A> directory, @NotNull NetworkClock clock, long searchIntervalMillis) {
        if (searchIntervalMillis < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid search interval: {0}", searchIntervalMillis);
        }

        this.directory = directory;
        this.clock     = clock;

        this.searchIntervalMillis = searchIntervalMillis;

        this.search            = directory.search();
        this.searchStartMillis = clock.getMillis();

        this.rooms  = List.of();
        this.failed = false;
    }

    /**
     * @return the least time between the starts of two searches in milliseconds, {@code 0} if each search starts as soon as the one before it is complete
     */
    public long getSearchIntervalMillis() {
        return this.searchIntervalMillis;
    }

    /**
     * @return the rooms of the last complete search, the joinable ones first, then those of another version or content of the mod
     */
    public @NotNull List<@NotNull FoundRoom<A>> getRooms() {
        return this.rooms;
    }

    /**
     * @return {@code true} if the last complete search could ask no source of rooms, {@code false} otherwise
     */
    public boolean isFailed() {
        return this.failed;
    }

    /**
     * @return {@code true} if a search runs, {@code false} while the list waits for the search interval to pass
     */
    public boolean isSearching() {
        return this.search != null;
    }


    /**
     * Takes the rooms of the running search once it is complete, drops the rooms whose hosts withdrew them while it runs
     * ({@link RoomSearch#isWithdrawn}), and starts the next search once the search interval passed since the last one started.
     *
     * @return {@code true} if a search completed and the list now holds its rooms, with their latest descriptions and latencies, {@code false} while the search runs or the list waits for the interval; a withdrawn room leaves the list either way
     * @throws IllegalStateException if the directory is closed
     */
    public boolean update() {
        RoomSearch<A> running = this.search;
        boolean completed = running != null && running.isComplete();

        if (running != null && completed) {
            List<FoundRoom<A>> found = new ArrayList<>(running.getRooms().size() + running.getOtherRooms().size());

            found.addAll(running.getRooms());
            found.addAll(running.getOtherRooms());

            this.search = null;
            this.rooms  = List.copyOf(found);
            this.failed = running.isFailed();
        } else if (running != null) {
            this.dropWithdrawnRooms(running);
        }

        long nowMillis = this.clock.getMillis();

        if (this.search == null && nowMillis - this.searchStartMillis >= this.searchIntervalMillis) {
            this.startSearch(nowMillis);
        }

        return completed;
    }

    /**
     * Drops the running search and starts a new one at once, whatever the search interval, for example after the user asked for a refresh;
     * the list keeps its rooms until the new search is complete.
     *
     * @throws IllegalStateException if the directory is closed
     */
    public void refresh() {
        this.startSearch(this.clock.getMillis());
    }

    private void dropWithdrawnRooms(@NotNull RoomSearch<A> running) {
        List<FoundRoom<A>> kept = null;

        for (int index = 0; index < this.rooms.size(); index++) {
            FoundRoom<A> room = this.rooms.get(index);

            if (running.isWithdrawn(room)) {
                if (kept == null) {
                    kept = new ArrayList<>(this.rooms.subList(0, index));
                }
            } else if (kept != null) {
                kept.add(room);
            }
        }

        if (kept != null) {
            this.rooms = List.copyOf(kept);
        }
    }

    private void startSearch(long nowMillis) {
        this.search            = this.directory.search();
        this.searchStartMillis = nowMillis;
    }
}
