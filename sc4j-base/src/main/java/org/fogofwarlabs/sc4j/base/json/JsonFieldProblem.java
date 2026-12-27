package org.fogofwarlabs.sc4j.base.json;

/**
 * Names what is wrong with a field of a JSON object that {@link JsonObjectReader} reads.
 */
public enum JsonFieldProblem {
    /**
     * A required field is absent or {@code null}.
     */
    MISSING,
    /**
     * A field has a value of another JSON type than the expected one.
     */
    TYPE,
    /**
     * A field has a value of the expected type outside the accepted values, such as an integer beyond the {@code int} range.
     */
    VALUE,
    /**
     * A field is present that no read of the object asked for.
     */
    UNKNOWN
}
