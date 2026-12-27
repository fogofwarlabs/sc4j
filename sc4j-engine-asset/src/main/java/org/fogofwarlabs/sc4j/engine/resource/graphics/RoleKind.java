package org.fogofwarlabs.sc4j.engine.resource.graphics;

/**
 * Tells what the texels of a layer of a {@link LayerRole} mean, for checks and for the choice of what a layer decodes to.
 */
public enum RoleKind {
    /**
     * Colour: red, green and blue with straight alpha. Only a colour layer may store palette indices.
     */
    COLOR,
    /**
     * One value, read from the red channel after the layer's {@link Swizzle}, such as a team colour mask strength or a shadow coverage.
     */
    SCALAR,
    /**
     * Values in several channels that only the materials of a game read, such as normals.
     */
    DATA
}
