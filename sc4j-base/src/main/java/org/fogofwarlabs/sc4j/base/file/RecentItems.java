package org.fogofwarlabs.sc4j.base.file;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps what was used last, newest first, as one line of text an item in a text file: a map name, a name in a folder
 * ({@link LocalFolder#findRelativePath}) or the location of a file ({@link LocalFile#getLocation}). An item gives no right to the file it names.
 * <p>
 * The file is written on every change. A file that cannot be read gives an empty list and a failed write is logged. Used by one thread.
 */
public final class RecentItems {
    /**
     * The number of items a list keeps unless it is read with another one.
     */
    public static final int DEFAULT_MAXIMUM_COUNT = 10;

    private static final @NotNull Logger LOGGER = Logger.of(RecentItems.class);
    private static final @NotNull String LINE_SEPARATOR = "\n";

    /**
     * Reads a list of at most {@value #DEFAULT_MAXIMUM_COUNT} items from its file.
     *
     * @param file the file of the list, which need not exist
     * @return the read list, kept in the file
     */
    public static @NotNull RecentItems read(@NotNull LocalFile file) {
        return read(file, DEFAULT_MAXIMUM_COUNT);
    }

    /**
     * Reads a list from its file.
     *
     * @param file         the file of the list, which need not exist
     * @param maximumCount the number of items the list keeps, at least {@code 1}
     * @return the read list, kept in the file
     */
    public static @NotNull RecentItems read(@NotNull LocalFile file, int maximumCount) {
        RecentItems list = new RecentItems(file, maximumCount);

        try {
            if (file.exists()) {
                for (String line : file.readText().lines().toList()) {
                    String item = line.strip();

                    if (!item.isEmpty() && !list.items.contains(item) && list.items.size() < maximumCount) {
                        list.items.add(item);
                    }
                }
            }
        } catch (IOException exception) {
            LOGGER.warning("RECENT ITEMS NOT READ: {0}: {1}", file, exception.getMessage());
        }

        return list;
    }


    private final @NotNull LocalFile file;
    private final int maximumCount;

    private final @NotNull List<@NotNull String> items;

    private RecentItems(@NotNull LocalFile file, int maximumCount) {
        if (maximumCount < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid number of recent items: {0}", maximumCount);
        }

        this.file         = file;
        this.maximumCount = maximumCount;

        this.items = new ArrayList<>();
    }

    /**
     * @return the items, newest first, copied
     */
    public @NotNull List<@NotNull String> getItems() {
        return List.copyOf(this.items);
    }


    /**
     * Puts an item first, removes its earlier entry, drops the oldest past the limit and writes the file.
     *
     * @param item the item, one line of text
     * @throws IllegalArgumentException if the text is empty or spans lines
     */
    public void add(@NotNull String item) {
        String text = item.strip();

        if (text.isEmpty() || text.lines().count() != 1) {
            throw Exceptions.newIllegalArgumentException("Invalid recent item: {0}", item);
        }

        this.items.remove(text);
        this.items.addFirst(text);

        while (this.items.size() > this.maximumCount) {
            this.items.removeLast();
        }

        this.write();
    }

    /**
     * Removes an item, such as a file that is gone, and writes the file.
     *
     * @param item the item
     * @return {@code true} if the list had the item, {@code false} otherwise
     */
    public boolean remove(@NotNull String item) {
        boolean removed = this.items.remove(item.strip());

        if (removed) {
            this.write();
        }

        return removed;
    }

    /**
     * Removes every item and writes the file.
     */
    public void clear() {
        this.items.clear();
        this.write();
    }

    private void write() {
        StringBuilder text = new StringBuilder();

        for (String item : this.items) {
            text.append(item).append(LINE_SEPARATOR);
        }

        try {
            this.file.writeText(text.toString());
        } catch (IOException exception) {
            LOGGER.warning("RECENT ITEMS NOT SAVED: {0}: {1}", this.file, exception.getMessage());
        }
    }
}
