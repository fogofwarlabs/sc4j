package org.fogofwarlabs.sc4j.example.client;

import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.example.content.ExampleContent;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Locale;

/**
 * Tests that every content type the default client shows has its own name in English and Korean, and that any other type is shown by its
 * content name.
 */
final class ExampleNamesTest {
    @Test
    void every_shown_type_has_a_name_in_english_and_korean() throws IOException {
        try (ExampleContent content = ExampleContent.open(ExampleNamesTest.class.getClassLoader())) {
            ExampleNames english = new ExampleNames(content, Locale.ENGLISH);
            ExampleNames korean = new ExampleNames(content, Locale.KOREAN);

            for (ContentType type : content.getShownTypes()) {
                Assertions.assertNotEquals(type.getId().getName(), english.getName(type), type.toString());
                Assertions.assertNotEquals(english.getName(type), korean.getName(type), type.toString());
            }
        }
    }

    @Test
    void get_name_should_return_the_content_name_of_a_type_the_client_does_not_show() throws IOException {
        try (ExampleContent content = ExampleContent.open(ExampleNamesTest.class.getClassLoader())) {
            OrderType move = content.getOrders().getStandardOrders().getType(StandardOrder.MOVE);

            Assertions.assertEquals(move.getId().getName(), new ExampleNames(content, Locale.ENGLISH).getName(move));
        }
    }
}
