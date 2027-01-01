/**
 * Defines the engine audio: the {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer} with its tree of
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioBus}es, the {@link org.fogofwarlabs.sc4j.engine.client.audio.SoundChannels} with their
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.ChannelPolicy}, {@link org.fogofwarlabs.sc4j.engine.client.audio.SoundCue}s and
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.PlayingSound} handles, shared buffers
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.SoundBank}), streamed sounds
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.StreamingSound}), music channels, the
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.MusicPlayer} and the {@link org.fogofwarlabs.sc4j.engine.client.audio.MusicPlaylist}, user
 * volumes ({@link org.fogofwarlabs.sc4j.engine.client.audio.VolumeSource}), streams, positional sound
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.SoundPositioning}) and the background fade
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.MasterFade}). Sound files are decoded by the codecs of the client platform
 * ({@link org.fogofwarlabs.sc4j.engine.resource.audio.SoundCodecs}).
 * <p>
 * The output backend is the {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice} with its
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioBuffer}s, {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioVoice}s and
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.StreamVoice}s. {@link org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice} plays on a
 * clock without output.
 */
@OpenToMods("Plays sound only.")
package org.fogofwarlabs.sc4j.engine.client.audio;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
