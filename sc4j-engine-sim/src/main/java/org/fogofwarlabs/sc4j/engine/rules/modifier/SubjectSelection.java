package org.fogofwarlabs.sc4j.engine.rules.modifier;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the subjects a modifier applies to: the listed types, or every type when none is listed. A query without subject
 * ({@link StatQuery#findSubject()}) is selected only when none is listed.
 *
 * @param <S> the subject identity type
 */
final class SubjectSelection<S extends ContentType> {
    private final @NotNull ContentType @NotNull [] subjects;

    /**
     * Creates a {@link SubjectSelection} instance.
     *
     * @param subjects the selected subjects, copied; none selects every subject
     */
    SubjectSelection(@NotNull S @NotNull [] subjects) {
        this.subjects = subjects.clone();
    }

    /**
     * Checks whether a subject is selected. Subjects are compared by identity.
     *
     * @param subject the subject, or {@code null} for a query without subject
     * @return {@code true} if the selection is empty or lists the subject, {@code false} otherwise
     */
    boolean contains(@Nullable S subject) {
        if (this.subjects.length == 0) {
            return true;
        }

        for (ContentType selected : this.subjects) {
            if (selected == subject) {
                return true;
            }
        }

        return false;
    }
}
