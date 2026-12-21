package sealmc.swe3tie.sealcore.modules.order;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderDeathReturnPolicyTest {

    @Test
    void openPolicyRoutesToItemsToKeepWhenInventoryIsKept() {
        OrderDeathReturnPolicy policy = new OrderDeathReturnPolicy();
        List<String> keep = new ArrayList<>();
        List<String> drops = new ArrayList<>();
        List<String> locationDrops = new ArrayList<>();

        List<String> items = List.of("diamond", "emerald");
        policy.dispatch(items, true, keep::addAll, drops::addAll, locationDrops::addAll);

        assertEquals(List.of("diamond", "emerald"), keep);
        assertTrue(drops.isEmpty());
        assertTrue(locationDrops.isEmpty());
        assertFalse(policy.isClosed());
    }

    @Test
    void openPolicyRoutesToDropsWhenInventoryIsNotKept() {
        OrderDeathReturnPolicy policy = new OrderDeathReturnPolicy();
        List<String> keep = new ArrayList<>();
        List<String> drops = new ArrayList<>();
        List<String> locationDrops = new ArrayList<>();

        List<String> items = List.of("wheat");
        policy.dispatch(items, false, keep::addAll, drops::addAll, locationDrops::addAll);

        assertTrue(keep.isEmpty());
        assertEquals(List.of("wheat"), drops);
        assertTrue(locationDrops.isEmpty());
    }

    @Test
    void closedPolicyRoutesToRegionDropCallbackWithoutMutatingEventLists() {
        OrderDeathReturnPolicy policy = new OrderDeathReturnPolicy();
        policy.close();

        List<String> keep = new ArrayList<>();
        List<String> drops = new ArrayList<>();
        List<String> locationDrops = new ArrayList<>();

        List<String> items = List.of("bedrock");
        policy.dispatch(items, true, keep::addAll, drops::addAll, locationDrops::addAll);
        policy.dispatch(items, false, keep::addAll, drops::addAll, locationDrops::addAll);

        assertTrue(keep.isEmpty());
        assertTrue(drops.isEmpty());
        assertEquals(List.of("bedrock", "bedrock"), locationDrops);
        assertTrue(policy.isClosed());
    }

    @Test
    void emptyItemsNeverInvokeAnyCallback() {
        OrderDeathReturnPolicy policy = new OrderDeathReturnPolicy();
        List<String> calls = new ArrayList<>();

        policy.dispatch(List.<String>of(), true, calls::addAll, calls::addAll, calls::addAll);
        policy.close();
        policy.dispatch(List.<String>of(), false, calls::addAll, calls::addAll, calls::addAll);

        assertTrue(calls.isEmpty());
    }
}
