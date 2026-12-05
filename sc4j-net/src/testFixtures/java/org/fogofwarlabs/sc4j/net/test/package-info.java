/**
 * Supplies the network tests of the engine and of mods with a network clock that only the test advances
 * ({@link org.fogofwarlabs.sc4j.net.test.ManualNetworkClock}) and a datagram endpoint that loses, duplicates, reorders and blocks what it sends
 * ({@link org.fogofwarlabs.sc4j.net.test.LossyDatagramEndpoint}).
 */
package org.fogofwarlabs.sc4j.net.test;
