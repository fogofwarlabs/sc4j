package org.fogofwarlabs.sc4j.engine.event;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Publishes the events of one type in one game to the listeners of the type, in registration order. A publishing system gets the channel once, in
 * its attach ({@link EventBus#getChannel}), and publishes through it:
 * {@snippet :
 * EventChannel<UnitRemovedEvent> removed = this.removed;
 *
 * if (removed.isListened()) {
 *     UnitRemovedEvent event = removed.prepare();
 *
 *     event.set(unit, cause);
 *     removed.publish(event);
 * }
 *}
 * With no enabled listener and no presentation subscription ({@link PresentationEventBus}) the publishing system reads one field and fills no
 * event.
 * <p>
 * The channel reuses one event object per dispatch depth. A listener that publishes an event of the same type gets the object of the next depth,
 * so the values of the outer event stay as they are. A publish fails when the dispatches nest deeper than {@link #MAXIMUM_DEPTH}; the depth goes
 * back when a listener fails. A publish calls the listeners that were enabled when it started; a change of a subscription applies from the next
 * publish. A steady game allocates nothing to publish.
 *
 * @param <E> the event class
 */
public final class EventChannel<E extends GameEvent> {
    /**
     * The largest number of nested dispatches of one channel.
     */
    public static final int MAXIMUM_DEPTH = 32;

    private static final int WORD_SHIFT = 6;
    private static final int WORD_MASK = Long.SIZE - 1;

    /**
     * Keeps a copy of each published event before the listeners are called, for the presentation ({@link StandardPresentationEventBus}).
     */
    interface Recorder {
        /**
         * Copies a published event.
         *
         * @param event the event, closed for filling
         */
        void record(@NotNull GameEvent event);
    }

    private final @NotNull EventType<E> type;

    private @NotNull GameEventListener<?> @NotNull [] listeners;
    private long @NotNull [] enabledWords;
    private int listenerCount;
    private @Nullable Recorder recorder;
    private boolean listened;

    private final @Nullable GameEvent @NotNull [] events;
    private final long @NotNull [] @Nullable [] dispatchedWords;
    private int depth;

    /**
     * Creates an {@link EventChannel} instance without listeners.
     *
     * @param type the type of the events
     */
    EventChannel(@NotNull EventType<E> type) {
        this.type = type;

        this.listeners     = new GameEventListener<?>[0];
        this.enabledWords  = new long[1];
        this.listenerCount = 0;
        this.recorder      = null;
        this.listened      = false;

        this.events          = new GameEvent[MAXIMUM_DEPTH];
        this.dispatchedWords = new long[MAXIMUM_DEPTH][];
        this.depth           = 0;
    }

    /**
     * @return the type of the events
     */
    public @NotNull EventType<E> getType() {
        return this.type;
    }

    /**
     * @return {@code true} if a listener of the type is enabled or the presentation copies its events, so the publishing system fills and
     *         publishes the event, {@code false} otherwise
     */
    public boolean isListened() {
        return this.listened;
    }


    /**
     * Returns the reused event object of the current dispatch depth, open for filling.
     *
     * @return the event to fill and publish
     * @throws IllegalStateException if the dispatches of the channel nest {@link #MAXIMUM_DEPTH} deep
     */
    @SuppressWarnings("unchecked")
    public @NotNull E prepare() {
        if (this.depth >= MAXIMUM_DEPTH) {
            throw Exceptions.newIllegalStateException("The events {0} nest deeper than {1} dispatches.", this.type, MAXIMUM_DEPTH);
        }

        GameEvent event = this.events[this.depth];

        if (event == null) {
            event = this.type.createEvent();

            this.events[this.depth] = event;
        }

        event.startFilling();

        return (E) event;
    }

    /**
     * Closes a prepared event for filling and calls the listeners that are enabled, in registration order.
     *
     * @param event the event {@link #prepare()} gave at the current depth, filled
     * @throws IllegalArgumentException if the event is not the one of the current depth
     * @throws IllegalStateException    if the event is not prepared or already published
     */
    public void publish(@NotNull E event) {
        if (this.depth >= MAXIMUM_DEPTH || this.events[this.depth] != event) {
            throw Exceptions.newIllegalArgumentException("The event is not the one the channel {0} prepared at depth {1}.", this.type, this.depth);
        }

        if (!event.isFilling()) {
            throw Exceptions.newIllegalStateException("The event {0} is published without a prepare.", this.type);
        }

        int wordCount = this.getWordCount();
        long firstWord = this.enabledWords[0];
        long[] words = null;

        if (wordCount > 1) {
            words = this.copyEnabledWords(wordCount);
        }

        Recorder recording = this.recorder;

        event.startDispatch();
        this.depth++;

        try {
            if (recording != null) {
                recording.record(event);
            }

            if (words == null) {
                this.dispatchWord(event, firstWord, 0);
            } else {
                for (int wordIndex = 0; wordIndex < wordCount; wordIndex++) {
                    this.dispatchWord(event, words[wordIndex], wordIndex << WORD_SHIFT);
                }
            }
        } finally {
            this.depth--;
            event.endDispatch();
        }
    }

    /**
     * Copies the enabled bits into the reused words of the current depth, so the dispatch keeps the listeners it starts with.
     */
    private long @NotNull [] copyEnabledWords(int wordCount) {
        long[] words = this.dispatchedWords[this.depth];

        if (words == null || words.length < wordCount) {
            words = new long[this.enabledWords.length];

            this.dispatchedWords[this.depth] = words;
        }

        System.arraycopy(this.enabledWords, 0, words, 0, wordCount);

        return words;
    }

    /**
     * Calls the listeners of one word of enabled bits in position order.
     */
    @SuppressWarnings("unchecked")
    private void dispatchWord(@NotNull E event, long word, int firstPosition) {
        long remaining = word;

        while (remaining != 0L) {
            int position = firstPosition + Long.numberOfTrailingZeros(remaining);

            ((GameEventListener<? super E>) this.listeners[position]).onEvent(event);

            remaining &= remaining - 1L;
        }
    }

    /**
     * Appends a listener after the listeners already registered.
     *
     * @param listener the listener
     * @param enabled  whether the listener starts enabled
     * @return the position of the listener in the channel
     */
    int addListener(@NotNull GameEventListener<? super E> listener, boolean enabled) {
        int position = this.listenerCount;

        if (position == this.listeners.length) {
            this.listeners = Arrays.copyOf(this.listeners, Math.max(1, position * 2));
        }

        if ((position >>> WORD_SHIFT) == this.enabledWords.length) {
            this.enabledWords = Arrays.copyOf(this.enabledWords, this.enabledWords.length * 2);
        }

        this.listeners[position] = listener;
        this.listenerCount++;

        this.setEnabled(position, enabled);

        return position;
    }

    /**
     * Returns a registered listener.
     *
     * @param position the position of the listener in the channel
     * @return the listener
     */
    @NotNull GameEventListener<?> getListener(int position) {
        return this.listeners[position];
    }

    /**
     * Sets whether a registered listener is called by the next publishes.
     *
     * @param position the position of the listener in the channel
     * @param enabled  whether the listener is called
     */
    void setEnabled(int position, boolean enabled) {
        long bit = 1L << (position & WORD_MASK);
        int wordIndex = position >>> WORD_SHIFT;

        if (enabled) {
            this.enabledWords[wordIndex] |= bit;
        } else {
            this.enabledWords[wordIndex] &= ~bit;
        }

        this.listened = this.recorder != null || this.hasEnabledListener();
    }

    /**
     * Sets the recorder that copies each published event before the listeners are called.
     *
     * @param recorder the recorder, or {@code null} for none
     */
    void setRecorder(@Nullable Recorder recorder) {
        this.recorder = recorder;
        this.listened = recorder != null || this.hasEnabledListener();
    }

    /**
     * @return the number of words that hold the enabled bits of the registered listeners, at least {@code 1}
     */
    private int getWordCount() {
        return Math.max(1, (this.listenerCount + WORD_MASK) >>> WORD_SHIFT);
    }

    /**
     * Checks whether a registered listener is enabled.
     */
    private boolean hasEnabledListener() {
        int wordCount = this.getWordCount();

        for (int wordIndex = 0; wordIndex < wordCount; wordIndex++) {
            if (this.enabledWords[wordIndex] != 0L) {
                return true;
            }
        }

        return false;
    }
}
