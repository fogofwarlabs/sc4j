/**
 * Holds the engine client framework that every mod's client runs on.
 * <p>
 * It covers the runtime host (window, loop, frame pacing), the scene stack, the renderer, text, dialogs and controls, input and key bindings,
 * selection and command issuing, console commands, audio, video clips, cursors, the read-only game view, the world view and its projection,
 * the HUD and game sessions with their default screen.
 * <p>
 * Client code reads the simulation and changes it only through commands. It is not simulation code and may use clocks and floating point.
 */
package org.fogofwarlabs.sc4j.engine.client;
