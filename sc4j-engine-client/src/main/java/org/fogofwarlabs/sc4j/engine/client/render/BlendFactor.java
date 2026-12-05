package org.fogofwarlabs.sc4j.engine.client.render;

/**
 * Names a factor of a {@link BlendMode}: what the drawn (source) or the present (destination) color or alpha is multiplied with before the two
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
     * The source color.
     */
    SOURCE_COLOR,
    /**
     * {@code 1} minus the source color.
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
     * The destination color.
     */
    DESTINATION_COLOR,
    /**
     * {@code 1} minus the destination color.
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
