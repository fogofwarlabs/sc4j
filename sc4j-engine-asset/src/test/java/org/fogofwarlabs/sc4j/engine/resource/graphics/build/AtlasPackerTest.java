package org.fogofwarlabs.sc4j.engine.resource.graphics.build;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests that packed rectangles stay inside the atlas without overlap, keep their alignment and padding, share places of equal content and
 * pack the same way every time.
 */
final class AtlasPackerTest {
    private static final int MAXIMUM_SIZE = 256;
    private static final int ALIGNMENT = 4;
    private static final int PADDING = 1;

    private static @NotNull List<@NotNull AtlasRequest> createRequests() {
        List<AtlasRequest> requests = new ArrayList<>();

        for (int index = 0; index < 20; index++) {
            requests.add(new AtlasRequest(3 + index * 5 % 17, 2 + index * 3 % 11, null));
        }

        requests.add(new AtlasRequest(0, 5, null));
        requests.add(new AtlasRequest(6, 6, "shared"));
        requests.add(new AtlasRequest(6, 6, "shared"));

        return requests;
    }

    private static boolean isOverlapping(@NotNull AtlasPlan plan, @NotNull List<@NotNull AtlasRequest> requests, int first, int second,
                                         int padding) {
        AtlasRequest a = requests.get(first);
        AtlasRequest b = requests.get(second);

        return plan.getX(first) < plan.getX(second) + b.getWidth() + padding && plan.getX(second) < plan.getX(first) + a.getWidth() + padding &&
               plan.getY(first) < plan.getY(second) + b.getHeight() + padding && plan.getY(second) < plan.getY(first) + a.getHeight() + padding;
    }

    @Test
    void pack_should_place_aligned_padded_rectangles_inside_the_atlas_without_overlap() {
        List<AtlasRequest> requests = createRequests();
        AtlasPlan plan = new AtlasPacker(MAXIMUM_SIZE, MAXIMUM_SIZE, ALIGNMENT, PADDING).pack(requests);
        int shared = requests.size() - 1;

        Assertions.assertEquals(requests.size(), plan.getRequestCount());
        Assertions.assertTrue(plan.getWidth() <= MAXIMUM_SIZE && plan.getHeight() <= MAXIMUM_SIZE);
        Assertions.assertEquals(plan.getX(shared - 1), plan.getX(shared), "equal content shares its place");
        Assertions.assertEquals(plan.getY(shared - 1), plan.getY(shared));

        for (int index = 0; index < requests.size(); index++) {
            AtlasRequest request = requests.get(index);

            if (request.getWidth() == 0 || request.getHeight() == 0) {
                continue;
            }

            Assertions.assertEquals(0, plan.getX(index) % ALIGNMENT);
            Assertions.assertEquals(0, plan.getY(index) % ALIGNMENT);
            Assertions.assertTrue(plan.getX(index) >= PADDING && plan.getY(index) >= PADDING);
            Assertions.assertTrue(plan.getX(index) + request.getWidth() + PADDING <= plan.getWidth());
            Assertions.assertTrue(plan.getY(index) + request.getHeight() + PADDING <= plan.getHeight());

            for (int other = 0; other < index; other++) {
                AtlasRequest otherRequest = requests.get(other);
                boolean empty = otherRequest.getWidth() == 0 || otherRequest.getHeight() == 0;

                if (!empty && (index != shared || other != shared - 1)) {
                    Assertions.assertFalse(isOverlapping(plan, requests, index, other, PADDING), index + " overlaps " + other);
                }
            }
        }
    }

    @Test
    void pack_should_give_the_same_plan_every_time() {
        AtlasPacker packer = new AtlasPacker(MAXIMUM_SIZE, MAXIMUM_SIZE, ALIGNMENT, PADDING);
        AtlasPlan first = packer.pack(createRequests());
        AtlasPlan second = packer.pack(createRequests());

        Assertions.assertEquals(first.getWidth(), second.getWidth());
        Assertions.assertEquals(first.getHeight(), second.getHeight());

        for (int index = 0; index < first.getRequestCount(); index++) {
            Assertions.assertEquals(first.getX(index), second.getX(index));
            Assertions.assertEquals(first.getY(index), second.getY(index));
        }
    }

    @Test
    void pack_should_reject_rectangles_that_do_not_fit_and_shared_keys_of_another_size() {
        AtlasPacker packer = new AtlasPacker(8, 8, 1, 0);

        Assertions.assertThrows(IllegalArgumentException.class, () -> packer.pack(List.of(new AtlasRequest(9, 1, null))));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> packer.pack(List.of(new AtlasRequest(2, 2, "key"), new AtlasRequest(2, 3, "key"))));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new AtlasPacker(8, 8, 0, 0));
        Assertions.assertEquals(1, packer.pack(List.of(new AtlasRequest(0, 0, null))).getWidth(), "an atlas has at least one texel");
    }
}
