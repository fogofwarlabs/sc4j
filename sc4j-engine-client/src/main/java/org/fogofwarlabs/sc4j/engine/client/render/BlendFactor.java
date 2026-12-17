package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Names a factor of a {@link BlendMode}: what the drawn (source) or the present (destination) colour or alpha is multiplied with before the two
 * are added.
 */
public enum BlendFactor {
    /**
     * {@code 0}.
     */
    ZERO,
    /**
     * {@code 1}.
     */
    ONE,
    /**
     * The source colour.
     */
    SOURCE_COLOR,
    /**
     * {@code 1} minus the source colour.
     */
    ONE_MINUS_SOURCE_COLOR,
    /**
     * The source alpha.
     */
    SOURCE_ALPHA,
    /**
     * {@code 1} minus the source alpha.
     */
    ONE_MINUS_SOURCE_ALPHA,
    /**
     * The destination colour.
     */
    DESTINATION_COLOR,
    /**
     * {@code 1} minus the destination colour.
     */
    ONE_MINUS_DESTINATION_COLOR,
    /**
     * The destination alpha.
     */
    DESTINATION_ALPHA,
    /**
     * {@code 1} minus the destination alpha.
     */
    ONE_MINUS_DESTINATION_ALPHA
}
