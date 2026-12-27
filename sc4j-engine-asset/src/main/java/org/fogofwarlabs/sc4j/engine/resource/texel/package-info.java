/**
 * Defines the texel vocabulary that resources and graphics devices share: {@link org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat}
 * names how texels are stored, uncompressed or in blocks, {@link org.fogofwarlabs.sc4j.engine.resource.texel.ByteContent} holds the bytes of
 * one level, resident or read from a file at each read within a {@link org.fogofwarlabs.sc4j.engine.resource.texel.ContentReadContext}, and
 * {@link org.fogofwarlabs.sc4j.engine.resource.texel.TexelDecoder} decodes block-compressed texels on the CPU. The engine decodes blocks but
 * has no encoder; block data comes from the files of a mod.
 */
package org.fogofwarlabs.sc4j.engine.resource.texel;
