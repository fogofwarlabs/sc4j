/**
 * Checks the code of mods before it is loaded: what mods may name ({@link org.fogofwarlabs.sc4j.check.ModAccess}), the check of a mod jar
 * ({@link org.fogofwarlabs.sc4j.check.ModChecker}) and the class files both read ({@link org.fogofwarlabs.sc4j.check.ClassTable},
 * {@link org.fogofwarlabs.sc4j.check.ClassSummary}, {@link org.fogofwarlabs.sc4j.check.MemberSummary}). No class of a mod or of the engine
 * is loaded for it.
 */
package org.fogofwarlabs.sc4j.check;
