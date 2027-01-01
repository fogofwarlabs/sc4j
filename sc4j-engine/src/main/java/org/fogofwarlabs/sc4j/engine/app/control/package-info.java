/**
 * Contains the control of a client by an external program. A client that was started with a control port
 * ({@link org.fogofwarlabs.sc4j.engine.mod.LaunchRequest#findControlPort()}) has a
 * {@link org.fogofwarlabs.sc4j.engine.app.control.ClientControl}. The {@link org.fogofwarlabs.sc4j.engine.app.control.ControlledFrameDriver} of the
 * client accepts connections of the Chrome DevTools Protocol on the port, holds and advances the games and the client time, and provides the
 * domains {@code Game}, {@code Page} and {@code Input} and, for script code, the object {@code control}.
 */
package org.fogofwarlabs.sc4j.engine.app.control;
