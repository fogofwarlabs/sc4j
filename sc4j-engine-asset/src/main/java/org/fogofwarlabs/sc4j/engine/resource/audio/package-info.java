/**
 * Defines the engine audio model: sound files as they are stored ({@link org.fogofwarlabs.sc4j.engine.resource.audio.EncodedSound}) with their
 * encodings ({@link org.fogofwarlabs.sc4j.engine.resource.audio.SoundEncoding}), the codecs that decode them at once or bit by bit
 * ({@link org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodec}, {@link org.fogofwarlabs.sc4j.engine.resource.audio.SoundStream}) and decoded
 * PCM samples ({@link org.fogofwarlabs.sc4j.engine.resource.audio.SoundClip}) that the client mixer plays. The mixer itself belongs to the client
 * framework.
 */
@OpenToMods("Decodes bytes in memory.")
package org.fogofwarlabs.sc4j.engine.resource.audio;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
