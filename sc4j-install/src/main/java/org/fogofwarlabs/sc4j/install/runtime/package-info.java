/**
 * Starts runtimes as separate processes: the program that starts the JVM ({@link org.fogofwarlabs.sc4j.install.runtime.RuntimeProgram}) from
 * an install's launch file ({@link org.fogofwarlabs.sc4j.install.runtime.InstalledRuntimeProgram}) or from a class path
 * ({@link org.fogofwarlabs.sc4j.install.runtime.ClasspathRuntimeProgram}), the command
 * ({@link org.fogofwarlabs.sc4j.install.runtime.RuntimeCommand}) and the started process with its output
 * ({@link org.fogofwarlabs.sc4j.install.runtime.RuntimeProcess}).
 */
package org.fogofwarlabs.sc4j.install.runtime;
