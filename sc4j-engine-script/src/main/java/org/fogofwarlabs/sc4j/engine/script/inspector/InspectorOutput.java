package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.IntFunction;

/**
 * Holds the outgoing messages of a session in the order in which they were added. The output holds at most {@value #LOG_LINE_LIMIT} log lines:
 * a further one removes the oldest, and one line with the number of removed lines is returned at the position of the first removed line. Other
 * messages are not removed; {@link #add} rejects a message if {@value #MESSAGE_LIMIT} are held.
 */
final class InspectorOutput {
    /**
     * The maximum number of queued log lines.
     */
    static final int LOG_LINE_LIMIT = 5_000;
    /**
     * The maximum number of queued messages that are no log lines.
     */
    static final int MESSAGE_LIMIT = 10_000;

    /**
     * Represents a message and its sequence number.
     */
    private static final class Message {
        private final long sequenceNumber;
        private final @NotNull String text;

        private Message(long sequenceNumber, @NotNull String text) {
            this.sequenceNumber = sequenceNumber;
            this.text           = text;
        }
    }


    private static long getSequenceNumber(@Nullable Message message) {
        return message == null ? Long.MAX_VALUE : message.sequenceNumber;
    }


    private final @NotNull IntFunction<@NotNull String> droppedLines;

    private final @NotNull Deque<@NotNull Message> messages;
    private final @NotNull Deque<@NotNull Message> logLines;
    private long nextSequenceNumber;

    private long droppedSequenceNumber;
    private int droppedCount;

    private boolean ended;

    /**
     * Creates an {@link InspectorOutput} instance without messages.
     *
     * @param droppedLines creates the log line that contains the number of dropped log lines
     */
    InspectorOutput(@NotNull IntFunction<@NotNull String> droppedLines) {
        this.droppedLines = droppedLines;

        this.messages           = new ArrayDeque<>();
        this.logLines           = new ArrayDeque<>();
        this.nextSequenceNumber = 0;

        this.droppedSequenceNumber = Long.MAX_VALUE;
        this.droppedCount          = 0;

        this.ended = false;
    }

    /**
     * @return {@code true} if the output has ended and is empty, {@code false} otherwise
     */
    synchronized boolean isFinished() {
        return this.ended && this.messages.isEmpty() && this.logLines.isEmpty() && this.droppedCount == 0;
    }


    /**
     * Adds a message that is no log line. Does nothing if the output has ended.
     *
     * @param text the message
     * @return {@code true} if the message was added or the output has ended, {@code false} otherwise
     */
    synchronized boolean add(@NotNull String text) {
        if (this.ended) {
            return true;
        }

        if (this.messages.size() >= MESSAGE_LIMIT) {
            return false;
        }

        this.messages.addLast(new Message(this.nextSequenceNumber++, text));
        this.notifyAll();

        return true;
    }

    /**
     * Adds a log line and removes the oldest one if more than {@value #LOG_LINE_LIMIT} are queued. Does nothing if the output has ended.
     *
     * @param text the log line
     */
    synchronized void addLogLine(@NotNull String text) {
        if (this.ended) {
            return;
        }

        this.logLines.addLast(new Message(this.nextSequenceNumber++, text));

        if (this.logLines.size() > LOG_LINE_LIMIT) {
            Message dropped = this.logLines.removeFirst();

            this.droppedSequenceNumber = Math.min(this.droppedSequenceNumber, dropped.sequenceNumber);
            this.droppedCount++;
        }

        this.notifyAll();
    }

    /**
     * Removes and returns the next message. If no message is queued and the output has not ended, waits up to the timeout.
     *
     * @param timeoutMillis the longest wait
     * @return the message, or {@code null} if no message is queued
     * @throws InterruptedException if the thread is interrupted while it waits
     */
    synchronized @Nullable String poll(long timeoutMillis) throws InterruptedException {
        if (!this.ended && this.messages.isEmpty() && this.logLines.isEmpty()) {
            this.wait(timeoutMillis);
        }

        long messageNumber = getSequenceNumber(this.messages.peekFirst());
        long logLineNumber = getSequenceNumber(this.logLines.peekFirst());

        if (this.droppedCount > 0 && this.droppedSequenceNumber < messageNumber) {
            String line = this.droppedLines.apply(this.droppedCount);

            this.droppedSequenceNumber = Long.MAX_VALUE;
            this.droppedCount          = 0;

            return line;
        }

        Message next = messageNumber < logLineNumber ? this.messages.pollFirst() : this.logLines.pollFirst();

        return next == null ? null : next.text;
    }

    /**
     * Ends the output. Queued messages remain available; messages that are added later are ignored.
     */
    synchronized void end() {
        this.ended = true;

        this.notifyAll();
    }
}
