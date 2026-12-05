package org.fogofwarlabs.sc4j.engine.content.property;

import org.fogofwarlabs.sc4j.engine.column.IntColumn;
import org.fogofwarlabs.sc4j.engine.content.definition.TypeDefinition;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Tests the bit set columns of a {@link TypeSetProperty}: a set of more members than one word holds keeps every member in its word.
 */
final class TypeSetPropertyTest {
    private static final int TAG_COUNT = 40;
    private static final int WORD_COUNT = 2;

    @Test
    void type_set_columns_hold_members_beyond_the_first_word() {
        ContentRegistry registry = new ContentRegistry();
        List<UnitTag> tags = new ArrayList<>(UnitTag.getEngineTags());
        UnitType knight = new UnitType(ContentId.of("test", "knight"));

        while (tags.size() < TAG_COUNT) {
            tags.add(registry.register(new UnitTag(ContentId.of("test", "tag-" + tags.size()))));
        }

        UnitTag lastOfFirstWord = tags.get(TypeSetProperty.WORD_BITS - 1);
        UnitTag firstOfSecondWord = tags.get(TypeSetProperty.WORD_BITS);
        UnitTag last = tags.get(TAG_COUNT - 1);

        registry.register(knight, new TypeDefinition.Builder<>(UnitType.KIND).add(UnitProperties.TAGS, UnitTag.WORKER)
                                                                             .add(UnitProperties.TAGS, firstOfSecondWord)
                                                                             .add(UnitProperties.TAGS, last)
                                                                             .build());

        ContentDefinition definition = registry.build();
        TypeTable<UnitType> units = GameContent.create(definition, 1).getTable(UnitType.KIND);
        IntColumn column = units.getColumn(UnitProperties.TAGS);
        int row = units.indexOf(knight);

        Assertions.assertEquals(WORD_COUNT, UnitProperties.TAGS.getWidth(definition));
        Assertions.assertEquals(WORD_COUNT, TypeSetProperty.getWordCount(TAG_COUNT));
        Assertions.assertTrue(units.has(UnitProperties.TAGS, knight, UnitTag.WORKER));
        Assertions.assertTrue(units.has(UnitProperties.TAGS, knight, firstOfSecondWord));
        Assertions.assertTrue(units.has(UnitProperties.TAGS, knight, last));
        Assertions.assertFalse(units.has(UnitProperties.TAGS, knight, lastOfFirstWord));
        Assertions.assertFalse(units.has(UnitProperties.TAGS, knight, UnitTag.STRUCTURE));
        Assertions.assertTrue(TypeSetProperty.contains(column, WORD_COUNT, row, TAG_COUNT - 1));
        Assertions.assertFalse(TypeSetProperty.contains(column, WORD_COUNT, row, TAG_COUNT - 2));

        units.set(UnitProperties.TAGS, knight, Set.of(lastOfFirstWord));

        Assertions.assertTrue(units.has(UnitProperties.TAGS, knight, lastOfFirstWord));
        Assertions.assertFalse(units.has(UnitProperties.TAGS, knight, firstOfSecondWord));
        Assertions.assertFalse(units.has(UnitProperties.TAGS, knight, UnitTag.WORKER));
    }
}
