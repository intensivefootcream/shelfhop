package app.shelfhop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Merging, searching and the export file, with library answers shaped like Audible's. */
public class LibraryTest {

    private static JSONObject item(String asin, String title, String author, String date,
                                   double pct, boolean finished) throws Exception {
        return new JSONObject()
                .put("asin", asin).put("title", title).put("subtitle", JSONObject.NULL)
                .put("authors", new JSONArray().put(new JSONObject().put("name", author)))
                .put("narrators", new JSONArray().put(new JSONObject().put("name", "Reader")))
                .put("series", new JSONArray().put(new JSONObject().put("title", "Saga").put("sequence", "2")))
                .put("runtime_length_min", 605)
                .put("purchase_date", date)
                .put("percent_complete", pct)
                .put("is_finished", finished)
                .put("content_delivery_type", "MultiPartBook")
                .put("product_images", new JSONObject().put("500", "https://m.media-amazon.com/images/I/x._SL500_.jpg"));
    }

    private static Library sample() throws Exception {
        Library lib = new Library();
        List<JSONObject> us = new ArrayList<>();
        us.add(item("B0US1", "The Long Road (Unabridged)", "Jane Doe", "2024-01-01T10:00:00Z", 40, false));
        us.add(item("B0US2", "Only In America", "Joe Bloggs", "2023-05-01T10:00:00Z", 0, false));
        List<JSONObject> uk = new ArrayList<>();
        uk.add(item("B0UK1", "The Long Road", "Jane Doe", "2025-03-01T10:00:00Z", 100, true));
        uk.add(item("B0UK2", "Élan Vital", "Zoë Writer", "2022-01-01T10:00:00Z", 12, false));
        lib.addItems("us", "acct1", us);
        lib.addItems("uk", "acct1", uk);
        return lib;
    }

    @Test
    public void sameBookInTwoStoresIsOneEntry() throws Exception {
        Library lib = sample();
        assertEquals(3, lib.books.size());
        assertEquals(1, lib.multiStoreCount());
        Library.Book road = lib.view("long road", "", false, Library.SORT_RECENT).get(0);
        assertEquals(2, road.copies.size());
        assertEquals("🇺🇸 🇬🇧", road.flags());
        assertTrue(road.finished());
        assertEquals(2, (int) lib.perStore.get("us"));
        assertEquals(2, (int) lib.perStore.get("uk"));
    }

    @Test
    public void filtersAndSorts() throws Exception {
        Library lib = sample();
        assertEquals(2, lib.view("", "uk", false, 0).size());
        assertEquals(1, lib.view("", "multi", false, 0).size());
        assertEquals(2, lib.view("", "", true, 0).size());
        assertEquals("accent-free search finds accented names", 1, lib.view("zoe elan", "", false, 0).size());
        assertEquals("narrator search", 3, lib.view("reader", "", false, 0).size());
        // Most recent purchase first: the UK copy of The Long Road is from 2025.
        assertEquals("The Long Road (Unabridged)", lib.view("", "", false, Library.SORT_RECENT).get(0).title);
        assertEquals("Élan Vital", lib.view("", "", false, Library.SORT_TITLE).get(0).title);
    }

    @Test
    public void jsonRoundTripAndExportHasNoAccount() throws Exception {
        Library lib = sample();
        lib.synced = "2026-12-14T19:00:00Z";
        Library back = Library.fromJson(lib.toJson());
        assertEquals(3, back.books.size());
        assertEquals("acct1", back.books.get(0).copies.get(0).account);
        assertEquals(1, back.multiStoreCount());  // keys rebuilt the same way
        String export = lib.toJson(true);
        assertFalse(export.contains("acct1"));
        assertTrue(export.contains("\"format\":1"));
    }

    @Test
    public void sameItemTwiceIsNotDoubled() throws Exception {
        Library lib = new Library();
        List<JSONObject> us = new ArrayList<>();
        us.add(item("B0US1", "A", "B", "2024-01-01T10:00:00Z", 0, false));
        lib.addItems("us", "a1", us);
        lib.addItems("us", "a2", us);
        assertEquals(1, lib.books.size());
        assertEquals(1, lib.books.get(0).copies.size());
    }

    @Test
    public void coverSizeCanBeChanged() {
        assertEquals("https://m.media-amazon.com/images/I/x._SL160_.jpg",
                Library.coverSized("https://m.media-amazon.com/images/I/x._SL500_.jpg", 160));
    }

    @Test
    public void lengthText() {
        assertEquals("10 h 5 min", Library.length(605));
        assertEquals("45 min", Library.length(45));
    }
}
