/**
 * Provides the work service, the one owner of every thread of a process: lifetimes ({@link org.fogofwarlabs.sc4j.base.work.WorkScope}),
 * scope-bound views of the shared pools ({@link org.fogofwarlabs.sc4j.base.work.WorkLane}, {@link org.fogofwarlabs.sc4j.base.work.ComputeLane})
 * and dedicated threads ({@link org.fogofwarlabs.sc4j.base.work.ServiceThread},
 * {@link org.fogofwarlabs.sc4j.base.work.DedicatedExecutor}). A program creates one {@link org.fogofwarlabs.sc4j.base.work.WorkService} and
 * hands scopes to the objects it creates.
 */
package org.fogofwarlabs.sc4j.base.work;
