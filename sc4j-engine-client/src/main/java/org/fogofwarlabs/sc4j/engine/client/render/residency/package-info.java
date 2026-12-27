/**
 * Keeps GPU resources resident: a {@link org.fogofwarlabs.sc4j.engine.client.render.residency.Residency} holds pools
 * ({@link org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPool}), each under a replaceable
 * {@link org.fogofwarlabs.sc4j.engine.client.render.residency.ResidencyPolicy}, whose entries
 * ({@link org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentSheet},
 * {@link org.fogofwarlabs.sc4j.engine.client.render.residency.ResidentResource}) are the drawer's handles. Entries are uploaded through an
 * {@link org.fogofwarlabs.sc4j.engine.client.render.upload.UploadService} when they are acquired or requested and released when they are
 * evicted.
 */
package org.fogofwarlabs.sc4j.engine.client.render.residency;
