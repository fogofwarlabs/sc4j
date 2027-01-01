package org.fogofwarlabs.sc4j.engine.client.console;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.text.StyledText;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Keeps the latest message lines of a client and the time since each was added, without drawing them: the message model of the
 * {@link Console}. A new line drops the oldest when the log holds its most lines; {@link #update} passes the time.
 */
public class MessageLog {
    /**
     * The largest age of a message line in milliseconds, kept below overflow.
     */
    private static final long MAXIMUM_LINE_AGE = Long.MAX_VALUE / 2;


    private final int maximumLines;

    private final @NotNull List<@NotNull StyledText> lines;
    private final long @NotNull [] ages;

    /**
     * Creates a {@link MessageLog} instance without lines.
     *
     * @param maximumLines the most lines the log keeps; older lines drop out
     * @throws IllegalArgumentException if the log keeps no line
     */
    public MessageLog(int maximumLines) {
        if (maximumLines < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid message line count: {0}", maximumLines);
        }

        this.maximumLines = maximumLines;

        this.lines = new ArrayList<>(maximumLines);
        this.ages  = new long[maximumLines];
    }

    /**
     * @return the most lines the log keeps
     */
    public int getMaximumLines() {
        return this.maximumLines;
    }

    /**
     * @return the lines, oldest first
     */
    public @NotNull List<@NotNull StyledText> getLines() {
        return new ArrayList<>(this.lines);
    }

    /**
     * @return the texts of the lines, oldest first
     */
    public @NotNull List<@NotNull String> getTexts() {
        List<String> texts = new ArrayList<>(this.lines.size());

        for (StyledText line : this.lines) {
            texts.add(line.getText());
        }

        return texts;
    }

    /**
     * @return the number of kept lines
     */
    public int getLineCount() {
        return this.lines.size();
    }

    /**
     * Returns a kept line.
     *
     * @param index the index of the line, {@code 0} for the oldest
     * @return the line
     * @throws IndexOutOfBoundsException if the log keeps no line of the index
     */
    public @NotNull StyledText getLine(int index) {
        return this.lines.get(index);
    }

    /**
     * Returns the time since a kept line was added, counted by {@link #update}.
     *
     * @param index the index of the line, {@code 0} for the oldest
     * @return the age of the line in milliseconds
     * @throws IndexOutOfBoundsException if the log keeps no line of the index
     */
    public long getAge(int index) {
        return this.ages[Objects.checkIndex(index, this.lines.size())];
    }


    /**
     * Adds a line in one colour ({@link #addLine(StyledText)}).
     *
     * @param line the line
     */
    public void addLine(@NotNull String line) {
        this.addLine(StyledText.of(line));
    }

    /**
     * Adds a line whose spans show in colours of their own, dropping the oldest when the log holds its most lines.
     *
     * @param line the line
     */
    public void addLine(@NotNull StyledText line) {
        if (this.lines.size() >= this.maximumLines) {
            this.lines.removeFirst();
            System.arraycopy(this.ages, 1, this.ages, 0, this.ages.length - 1);
        }

        this.ages[this.lines.size()] = 0;
        this.lines.addLast(line);
    }

    /**
     * Lets time pass for the kept lines.
     *
     * @param millis the time since the last update in milliseconds
     */
    public void update(long millis) {
        for (int index = 0; index < this.lines.size(); index++) {
            this.ages[index] = Math.min(this.ages[index] + Math.max(millis, 0), MAXIMUM_LINE_AGE);
        }
    }
}
