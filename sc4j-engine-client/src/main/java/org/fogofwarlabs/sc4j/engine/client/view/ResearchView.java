package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the research of one unit for the client ({@link UnitFacets#RESEARCH}): the tech or upgrade it researches and how far. The facet is
 * present while the unit researches.
 */
public interface ResearchView extends UnitFacet {
    /**
     * @return the tech or upgrade type the unit researches, or {@code null} if it researches nothing
     */
    @Nullable ContentType getResearchedType();

    /**
     * @return how far the research is, from {@code 0} (just started) to {@code 1} (done)
     */
    float getProgress();
}
