/**
 * Defines the client platform: the {@link org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform} that chooses every device of a client
 * (window system with input and graphics device, audio device, sound and video decoders, tick clock), the optional operating system
 * {@link org.fogofwarlabs.sc4j.engine.client.platform.PlatformExtras} (pointer speed, gamma ramp), and the
 * {@link org.fogofwarlabs.sc4j.engine.client.platform.HeadlessPlatform} of tests and tools, which needs no screen, sound output or native
 * library. The desktop platform on LWJGL is in the module {@code sc4j-engine-client-lwjgl}.
 */
package org.fogofwarlabs.sc4j.engine.client.platform;
