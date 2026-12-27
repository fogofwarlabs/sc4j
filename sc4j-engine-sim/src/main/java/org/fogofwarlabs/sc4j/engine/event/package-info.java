/**
 * Defines simulation events: the notifications a system publishes when it decides and when it changed the game.
 * <p>
 * An {@link org.fogofwarlabs.sc4j.engine.event.EventType} names one kind of event. A {@link org.fogofwarlabs.sc4j.engine.event.PreEvent} comes
 * before the system decides; its listeners change the values the system decides with through setters and may cancel it. A
 * {@link org.fogofwarlabs.sc4j.engine.event.PostEvent} comes after the change and is read-only. Each game has one
 * {@link org.fogofwarlabs.sc4j.engine.event.EventBus}; listeners register on it while the game is created and get a
 * {@link org.fogofwarlabs.sc4j.engine.event.Subscription} that disables, enables or removes them later. A publishing system publishes through the
 * {@link org.fogofwarlabs.sc4j.engine.event.EventChannel} of the type.
 * <p>
 * Listeners run inside the tick, at the place of the publish, in registration order. Every listener of a pre-event is called, also once one
 * cancelled it; a listener that does not act on a cancelled event checks the cancellation itself. Whether each listener is enabled is part of the
 * state hash and the snapshot, so rollbacks, replays and every peer see the same listeners.
 * <p>
 * Determinism contract: listeners keep their state in the state hash and the snapshot, draw random values only from the game's random generator,
 * and use no clock, no floating point and no identity hash order. The engine does not check what a listener calls; a listener is responsible for
 * using the engine soundly at the place of the event.
 * <p>
 * The client hears the post-events of the simulation it shows on a {@link org.fogofwarlabs.sc4j.engine.event.PresentationEventBus}, outside the
 * ticks: a presentable type copies its events ({@link org.fogofwarlabs.sc4j.engine.event.EventCopier}), and the bus delivers the copies once
 * across rollbacks, retracts those a rollback took back or changed, and delivers confirmed ones once their tick is confirmed
 * ({@link org.fogofwarlabs.sc4j.engine.event.Delivery}). Its subscriptions are client state, outside the state hash and the snapshot.
 */
package org.fogofwarlabs.sc4j.engine.event;
