/**
 * Runs one mod in the process without a command line, a launcher or a window of its own: the {@link org.fogofwarlabs.sc4j.engine.mod.host.ModHost}
 * boots a mod from a {@link org.fogofwarlabs.sc4j.engine.mod.host.ModSource} (a mod jar, or a mod instance of the caller's class path) with
 * {@link org.fogofwarlabs.sc4j.engine.mod.host.ModHostOptions}, launches it and shuts it down in reverse order, or runs one of its tools without it.
 * <p>
 * A mod jar is loaded in its own class loader, with the platform and mod API packages protected, over the class loaders of the mods its
 * manifest requires; these class loaders are internal to this package. The runtime, the tests of a mod and the tools all boot a mod here.
 */
package org.fogofwarlabs.sc4j.engine.mod.host;
