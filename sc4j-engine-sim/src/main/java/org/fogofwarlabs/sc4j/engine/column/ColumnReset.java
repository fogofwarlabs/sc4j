package org.fogofwarlabs.sc4j.engine.column;

/**
 * Defines what happens to a column value when its pool slot is allocated again.
 */
public enum ColumnReset {
    /**
     * The pool sets the value to the column default when the slot is allocated.
     */
    ON_ALLOCATE,
    /**
     * The value stays as the previous use of the slot left it.
     */
    KEEP
}
