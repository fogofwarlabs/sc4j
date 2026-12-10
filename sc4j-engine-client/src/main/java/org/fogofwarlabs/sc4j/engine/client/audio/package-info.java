/**
 * Defines the engine audio: the {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer} with its
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioBus}es, the {@link org.fogofwarlabs.sc4j.engine.client.audio.SoundChannels} with their
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.ChannelPolicy} and {@link org.fogofwarlabs.sc4j.engine.client.audio.SoundCue}s, music
 * channels and the {@link org.fogofwarlabs.sc4j.engine.client.audio.MusicPlayer}, user volumes
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.VolumeSource}), decoded samples ({@link org.fogofwarlabs.sc4j.engine.client.audio.WaveData},
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder}), streams, positional sound
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.SoundPositioning}) and the background fade
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.MasterFade}).
 * <p>
 * The output backend is the {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice} with its
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioBuffer}s, {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioVoice}s and
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.StreamVoice}s. {@link org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice} plays on a
 * clock without output.
 */
package org.fogofwarlabs.sc4j.engine.client.audio;
