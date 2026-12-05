/**
 * Defines the pooled simulation objects: {@link org.fogofwarlabs.sc4j.engine.entity.Entity}, the open entity kinds
 * ({@link org.fogofwarlabs.sc4j.engine.entity.EntityKind}) with the engine kinds {@link org.fogofwarlabs.sc4j.engine.entity.Unit#KIND} and
 * {@link org.fogofwarlabs.sc4j.engine.entity.Projectile#KIND}, and the references to entities
 * ({@link org.fogofwarlabs.sc4j.engine.entity.EntityRef}).
 * <p>
 * An entity is one persistent slot of the pool of its kind ({@code entity.pool}): the game creates one pool per kind the game definition
 * registers, with the kind's pool capacity and the factory the definition sets for the kind (a mod's subclass of an engine entity class), creates
 * every slot object when it is created and reuses the slots, so the simulation allocates nothing per tick. An entity holds only its identity and
 * the engine fields of its kind (a unit: owner, type and position); what a system keeps per entity lives in the columns the system declares
 * for the kind ({@code engine.column}), arrays indexed by the entity index that the pool hashes and snapshots, and a reference to another
 * entity lives in a reference column ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityRefColumn}).
 */
package org.fogofwarlabs.sc4j.engine.entity;
