/**
 * Defines the engine audio: the mixer ({@link org.fogofwarlabs.sc4j.engine.client.audio.AudioMixer}) with its buses
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.AudioBus}), sound channels with replaceable channel rules
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.SoundChannels}, {@link org.fogofwarlabs.sc4j.engine.client.audio.ChannelPolicy},
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.SoundCue}), music channels and the music player with ducking and fades
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.MusicPlayer}), the volumes the user sets that a bus or the music player follows
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.VolumeSource}), decoded samples and the sound decoder of the platform
 * ({@link org.fogofwarlabs.sc4j.engine.client.audio.WaveData}, {@link org.fogofwarlabs.sc4j.engine.client.audio.SoundDecoder}), streams,
 * positional volume and stereo position ({@link org.fogofwarlabs.sc4j.engine.client.audio.SoundPositioning}) and the fade factor of the
 * sound in the background ({@link org.fogofwarlabs.sc4j.engine.client.audio.MasterFade}); and its output backend, the
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioDevice} with its {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioBuffer}s,
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.AudioVoice}s and {@link org.fogofwarlabs.sc4j.engine.client.audio.StreamVoice}s, and the
 * {@link org.fogofwarlabs.sc4j.engine.client.audio.SilentAudioDevice} that plays on a clock without output. The client platform opens the
 * device.
 */
package org.fogofwarlabs.sc4j.engine.client.audio;
