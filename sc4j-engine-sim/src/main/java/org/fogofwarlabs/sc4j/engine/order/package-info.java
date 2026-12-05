/**
 * Defines the order system (the per-unit order queues and the per-tick dispatch of the current order), the target of an order
 * ({@link org.fogofwarlabs.sc4j.engine.order.OrderTarget}, reusable {@link org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget}), the one check
 * of a given order ({@link org.fogofwarlabs.sc4j.engine.order.OrderValidator}, engine default
 * {@link org.fogofwarlabs.sc4j.engine.order.StandardOrderValidator}), the order behavior of an order type and the registry of the behaviors, the
 * engine default {@link org.fogofwarlabs.sc4j.engine.order.StandardOrderSystem} and the order system of a game without orders
 * ({@link org.fogofwarlabs.sc4j.engine.order.NoOrders}).
 */
package org.fogofwarlabs.sc4j.engine.order;
