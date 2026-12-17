/**
 * Holds the display scale model: an interface is laid out in logical units, and one logical unit covers
 * {@link org.fogofwarlabs.sc4j.engine.client.display.DisplayScale#getScale} physical pixels.
 * {@link org.fogofwarlabs.sc4j.engine.client.display.UiSurface} is the logical surface of one frame, and
 * {@link org.fogofwarlabs.sc4j.engine.client.display.LetterboxFit} fits an interface of a fixed design size into it.
 * {@link org.fogofwarlabs.sc4j.engine.client.display.DetailSet} holds a resource with its detail versions at whole multiples of its size.
 */
package org.fogofwarlabs.sc4j.engine.client.display;
