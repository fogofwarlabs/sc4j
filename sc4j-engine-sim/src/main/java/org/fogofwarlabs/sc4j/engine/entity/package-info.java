/**
 * Defines the pooled simulation objects: {@link org.fogofwarlabs.sc4j.engine.entity.Entity}, the open entity kinds
 * ({@link org.fogofwarlabs.sc4j.engine.entity.EntityKind}) with the engine kinds {@link org.fogofwarlabs.sc4j.engine.entity.Unit#KIND} and
 * {@link org.fogofwarlabs.sc4j.engine.entity.Projectile#KIND}, and the references to entities
 * ({@link org.fogofwarlabs.sc4j.engine.entity.EntityRef}).
 * <p>
 * An entity is one persistent slot of the pool of its kind ({@code entity.pool}). A game creates one pool per registered kind and every slot
 * object up front, and reuses the slots. An entity holds its index and the engine fields of its kind; per-entity system state lives in the
 * columns declared for the kind ({@code engine.column}), and a reference to another entity in a reference column
 * ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn}).
 */
package org.fogofwarlabs.sc4j.engine.entity;
