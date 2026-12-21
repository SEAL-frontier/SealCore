package sealmc.swe3tie.sealcore.core.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaginationTest {

    @Test
    void totalPagesNeverDropsBelowOne() {
        assertEquals(1, Pagination.totalPages(0, 10));
        assertEquals(1, Pagination.totalPages(1, 10));
        assertEquals(1, Pagination.totalPages(10, 10));
        assertEquals(2, Pagination.totalPages(11, 10));
        assertEquals(3, Pagination.totalPages(25, 10));
    }

    @Test
    void totalPagesTreatsNonPositivePageSizeAsOne() {
        assertEquals(5, Pagination.totalPages(5, 0));
        assertEquals(5, Pagination.totalPages(5, -3));
    }

    @Test
    void pageSliceClampsOutOfRangePages() {
        List<Integer> items = List.of(1, 2, 3, 4, 5);
        assertEquals(List.of(1, 2), Pagination.pageSlice(items, 0, 2));
        assertEquals(List.of(1, 2), Pagination.pageSlice(items, -7, 2));
        assertEquals(List.of(5), Pagination.pageSlice(items, 99, 2));
    }

    @Test
    void pageSliceReturnsEmptyForEmptyInput() {
        List<Integer> empty = List.of();
        List<Integer> slice = Pagination.pageSlice(empty, 1, 10);
        assertTrue(slice.isEmpty());
        assertSame(List.of(), slice);
    }

    @Test
    void pageSliceReturnsLastPartialPage() {
        List<Integer> items = List.of(1, 2, 3, 4, 5);
        assertEquals(List.of(5), Pagination.pageSlice(items, 3, 2));
    }
}
