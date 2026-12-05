/**
 * Defines the runtime host: the window system and its windows with their graphics devices
 * ({@link org.fogofwarlabs.sc4j.engine.client.host.ClientHost}, {@link org.fogofwarlabs.sc4j.engine.client.host.HostWindow}, created by the
 * {@link org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform}), the frame loop that drives a
 * {@link org.fogofwarlabs.sc4j.engine.client.host.HostApplication}, frame pacing ({@link org.fogofwarlabs.sc4j.engine.client.host.FramePacer},
 * {@link org.fogofwarlabs.sc4j.engine.client.host.PresentThrottle}), vertical sync ({@link org.fogofwarlabs.sc4j.engine.client.host.VsyncMode}),
 * the aspect ratio range of a logical screen ({@link org.fogofwarlabs.sc4j.engine.client.host.AspectRange}), the window's input as engine input
 * events ({@link org.fogofwarlabs.sc4j.engine.client.host.WindowInput}), the window's input method
 * ({@link org.fogofwarlabs.sc4j.engine.client.host.TextInputMethod}), the contracts of the platform services: the system pointer speed
 * ({@link org.fogofwarlabs.sc4j.engine.client.host.SystemPointerSpeed}) and the host tick clock
 * ({@link org.fogofwarlabs.sc4j.engine.client.host.HostTickClock}), and the frame phase timing diagnostic
 * ({@link org.fogofwarlabs.sc4j.engine.client.host.FrameTiming}).
 */
package org.fogofwarlabs.sc4j.engine.client.host;
