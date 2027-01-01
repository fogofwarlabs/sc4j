package org.fogofwarlabs.sc4j.base.file;

import org.fogofwarlabs.sc4j.base.permission.PermissionStore;
import org.fogofwarlabs.sc4j.base.permission.RecordingPermissionPrompt;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Tests the order, the limit and the file of a list of recent items.
 */
final class RecentItemsTest {
    private static final int MAXIMUM_COUNT = 3;

    @Test
    void add_should_keep_the_newest_first_and_each_once(@TempDir @NotNull Path folder) {
        LocalFile file = LocalFile.of(folder.resolve("recent.txt"));
        RecentItems items = RecentItems.read(file, MAXIMUM_COUNT);

        for (String item : List.of("a", "b", "c", " a ", "d")) {
            items.add(item);
        }

        Assertions.assertEquals(List.of("d", "a", "c"), items.getItems());
        Assertions.assertEquals(List.of("d", "a", "c"), RecentItems.read(file, MAXIMUM_COUNT).getItems());
        Assertions.assertEquals(List.of("d", "a"), RecentItems.read(file, 2).getItems());
    }

    @Test
    void remove_and_clear_should_write_the_file(@TempDir @NotNull Path folder) {
        LocalFile file = LocalFile.of(folder.resolve("recent.txt"));
        RecentItems items = RecentItems.read(file);

        items.add("a");
        items.add("b");

        Assertions.assertTrue(items.remove("a"));
        Assertions.assertFalse(items.remove("a"));
        Assertions.assertEquals(List.of("b"), RecentItems.read(file).getItems());

        items.clear();

        Assertions.assertEquals(List.of(), RecentItems.read(file).getItems());
    }

    @Test
    void add_should_refuse_a_text_that_is_not_one_line(@TempDir @NotNull Path folder) {
        RecentItems items = RecentItems.read(LocalFile.of(folder.resolve("recent.txt")));

        for (String item : List.of("", "  ", "a\nb", "a\rb")) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> items.add(item));
        }

        Assertions.assertEquals(List.of(), items.getItems());
        Assertions.assertThrows(IllegalArgumentException.class, () -> RecentItems.read(LocalFile.of(folder.resolve("recent.txt")), 0));
    }

    @Test
    void read_should_take_a_file_edited_by_hand(@TempDir @NotNull Path folder) throws IOException {
        Path file = Files.writeString(folder.resolve("recent.txt"), " a \r\n\r\nb\na\nc\nd\n");

        Assertions.assertEquals(List.of("a", "b", "c"), RecentItems.read(LocalFile.of(file), MAXIMUM_COUNT).getItems());
    }

    @Test
    void a_file_that_cannot_be_used_should_give_an_empty_list_that_still_works(@TempDir @NotNull Path folder) throws IOException {
        Path broken = Files.write(folder.resolve("broken.txt"), new byte[]{(byte) 0xff, (byte) 0xfe});
        PermissionStore store = new PermissionStore(folder.resolve("mod"), RecordingPermissionPrompt.refusing(), Runnable::run);
        RecentItems closed = RecentItems.read(LocalFile.of(folder.resolve("closed.txt"), store));

        closed.add("a");

        Assertions.assertEquals(List.of(), RecentItems.read(LocalFile.of(broken)).getItems());
        Assertions.assertEquals(List.of("a"), closed.getItems());
        Assertions.assertFalse(Files.exists(folder.resolve("closed.txt")));
    }

    @Test
    void an_item_that_names_a_file_asks_nothing(@TempDir @NotNull Path folder) {
        RecordingPermissionPrompt prompt = RecordingPermissionPrompt.refusing();
        PermissionStore store = new PermissionStore(folder.resolve("mod"), prompt, Runnable::run);
        RecentItems items = RecentItems.read(LocalFolder.of(folder.resolve("mod"), store).getFile("recent.txt"));

        items.add(LocalFile.of(folder.resolve("outside"), store).getLocation());

        Assertions.assertEquals(List.of(folder.resolve("outside").toString()), items.getItems());
        Assertions.assertEquals(List.of(), prompt.getQuestions());
    }
}
