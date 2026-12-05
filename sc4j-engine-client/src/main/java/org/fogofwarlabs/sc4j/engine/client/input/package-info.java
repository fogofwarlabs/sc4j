/**
 * Holds the engine input model: {@link org.fogofwarlabs.sc4j.engine.client.input.InputEvent} (keys, typed characters, pointer
 * movements, button presses and releases, wheel movements, input method compositions and dropped files) with
 * {@link org.fogofwarlabs.sc4j.engine.client.input.Key}, {@link org.fogofwarlabs.sc4j.engine.client.input.KeyModifier} and
 * {@link org.fogofwarlabs.sc4j.engine.client.input.PointerButton}, the {@link org.fogofwarlabs.sc4j.engine.client.input.InputListener} that
 * receives the events, the {@link org.fogofwarlabs.sc4j.engine.client.input.InputHandler} step of a screen's input route, the
 * {@link org.fogofwarlabs.sc4j.engine.client.input.DoublePressDetector} of button presses, and the key binding table of an input mode
 * ({@link org.fogofwarlabs.sc4j.engine.client.input.KeyBindingTable}, {@link org.fogofwarlabs.sc4j.engine.client.input.KeyBinding} of a
 * {@link org.fogofwarlabs.sc4j.engine.client.input.Hotkey}), and the {@link org.fogofwarlabs.sc4j.engine.client.input.PointerCapture} that
 * holds the running {@link org.fogofwarlabs.sc4j.engine.client.input.PointerDrag} of a client.
 * <p>
 * The host window feeds the events ({@link org.fogofwarlabs.sc4j.engine.client.host.WindowInput}); the client's layer stack
 * ({@link org.fogofwarlabs.sc4j.engine.client.ui.UiLayerStack#handleInput}) and then its current scene
 * ({@link org.fogofwarlabs.sc4j.engine.client.scene.SceneSwitcher#handleInput}) take them.
 */
package org.fogofwarlabs.sc4j.engine.client.input;
