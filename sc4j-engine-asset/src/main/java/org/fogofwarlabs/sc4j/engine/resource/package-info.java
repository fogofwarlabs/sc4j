/**
 * Defines how the engine obtains the resources of a mod: the typed {@link org.fogofwarlabs.sc4j.engine.resource.ResourceProvider} a mod
 * registers, the {@link org.fogofwarlabs.sc4j.engine.resource.ResourceType} keys that name a kind of resource with its model class, the
 * {@link org.fogofwarlabs.sc4j.engine.resource.ResourceKey} that names one resource, the
 * {@link org.fogofwarlabs.sc4j.engine.resource.ResourceLoader} that reads one type from its files
 * ({@link org.fogofwarlabs.sc4j.engine.resource.ResourceFiles}) and the failure contract
 * ({@link org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException}).
 * <p>
 * The engine types ({@link org.fogofwarlabs.sc4j.engine.resource.ResourceTypes}) load the engine resource model: sprite sheets, texture
 * sheets, palettes, tile graphics, tileset legends and pictures ({@code resource.graphics}), sound clips ({@code resource.audio}), string
 * tables and font faces ({@code resource.text}) and raw files ({@link org.fogofwarlabs.sc4j.engine.resource.RawFile}) that a client reads
 * itself. A mod declares a type for each format of its own and loads it through the same provider; how a mod stores its data is its own
 * business, and the engine standard data pack ({@code resource.pack}) is one such provider.
 * <p>
 * Resources are loaded outside the simulation, before or between games; content, the animation library included, is read from content
 * files, not through a provider. A loaded model object is immutable, so every game, scene and renderer may share it.
 */
package org.fogofwarlabs.sc4j.engine.resource;
