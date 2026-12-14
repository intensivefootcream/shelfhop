package app.shelfhop;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The merged library: one entry per book, with a "copy" for every store that has it.
 * The same book bought in the US and the UK usually has two different ASINs, so books
 * are matched on title + first author instead.
 *
 * The same JSON is the app's cache and the export file the web viewer opens.
 * It holds no sign-in data.
 */
final class Library {
    static final int FORMAT = 1;

    static final class Copy {
        String market;
        String asin;
        String purchased = "";   // ISO date-time
        int percent;             // 0..100
        boolean finished;
        String delivery = "";    // SinglePartBook, MultiPartBook, ...
        String account = "";     // which sign-in has it (device serial; not exported)
    }

    static final class Book {
        String key;
        String title = "";
        String subtitle = "";
        String authors = "";
        String narrators = "";
        String series = "";
        String seriesPos = "";
        int minutes;
        String released = "";
        String cover = "";
        String language = "";
        String type = "";
        final List<Copy> copies = new ArrayList<>();

        String latestPurchase() {
            String best = "";
            for (Copy c : copies) if (c.purchased.compareTo(best) > 0) best = c.purchased;
            return best;
        }

        int bestPercent() {
            int p = 0;
            for (Copy c : copies) p = Math.max(p, c.finished ? 100 : c.percent);
            return p;
        }

        boolean finished() {
            for (Copy c : copies) if (c.finished) return true;
            return false;
        }

        boolean inMarket(String code) {
            for (Copy c : copies) if (c.market.equals(code)) return true;
            return false;
        }

        String flags() {
            StringBuilder sb = new StringBuilder();
            for (Copy c : copies) {
                String f = Market.byCode(c.market).flag;
                if (sb.indexOf(f) < 0) sb.append(f).append(' ');
            }
            return sb.toString().trim();
        }

        String searchText() {
            return fold(title + " " + subtitle + " " + authors + " " + narrators + " " + series);
        }
    }

    final List<Book> books = new ArrayList<>();
    final Map<String, Integer> perStore = new LinkedHashMap<>();
    String synced = "";

    // ---------------------------------------------------------------- building

    /** Adds one store's raw library items to the merged list. */
    void addItems(String market, String account, List<JSONObject> items) {
        Map<String, Book> byKey = new LinkedHashMap<>();
        for (Book b : books) byKey.put(b.key, b);
        int count = 0;
        for (JSONObject o : items) {
            String asin = o.optString("asin");
            if (asin.isEmpty()) continue;
            Book parsed = parseItem(o);
            Book b = byKey.get(parsed.key);
            if (b == null) {
                b = parsed;
                byKey.put(b.key, b);
                books.add(b);
            } else {
                fillMissing(b, parsed);
            }
            boolean dupe = false;
            for (Copy c : b.copies) {
                if (c.market.equals(market) && c.asin.equals(asin)) dupe = true;
            }
            if (dupe) continue;
            Copy c = new Copy();
            c.market = market;
            c.asin = asin;
            c.purchased = o.optString("purchase_date", "");
            if (o.isNull("purchase_date")) c.purchased = "";
            c.percent = (int) Math.round(o.optDouble("percent_complete", 0));
            if (Double.isNaN(o.optDouble("percent_complete", 0))) c.percent = 0;
            c.finished = o.optBoolean("is_finished", false);
            c.delivery = o.isNull("content_delivery_type") ? "" : o.optString("content_delivery_type", "");
            c.account = account == null ? "" : account;
            b.copies.add(c);
            count++;
        }
        if (count > 0) perStore.put(market, (perStore.containsKey(market) ? perStore.get(market) : 0) + count);
    }

    static Book parseItem(JSONObject o) {
        Book b = new Book();
        b.title = str(o, "title");
        b.subtitle = str(o, "subtitle");
        b.authors = names(o.optJSONArray("authors"));
        b.narrators = names(o.optJSONArray("narrators"));
        JSONArray series = o.optJSONArray("series");
        if (series != null && series.length() > 0) {
            JSONObject s = series.optJSONObject(0);
            if (s != null) {
                b.series = str(s, "title");
                b.seriesPos = str(s, "sequence");
            }
        }
        b.minutes = o.optInt("runtime_length_min", 0);
        b.released = str(o, "release_date");
        JSONObject img = o.optJSONObject("product_images");
        if (img != null) {
            for (String size : new String[]{"500", "1024", "252", "900"}) {
                if (img.has(size)) {
                    b.cover = img.optString(size);
                    break;
                }
            }
        }
        b.language = str(o, "language");
        b.type = str(o, "content_type");
        String firstAuthor = b.authors.contains(",") ? b.authors.substring(0, b.authors.indexOf(',')) : b.authors;
        b.key = keyOf(b.title, firstAuthor);
        if (b.key.equals("|")) b.key = "asin:" + o.optString("asin");
        return b;
    }

    private static void fillMissing(Book into, Book from) {
        if (into.cover.isEmpty()) into.cover = from.cover;
        if (into.narrators.isEmpty()) into.narrators = from.narrators;
        if (into.series.isEmpty()) {
            into.series = from.series;
            into.seriesPos = from.seriesPos;
        }
        if (into.minutes == 0) into.minutes = from.minutes;
        if (into.subtitle.isEmpty()) into.subtitle = from.subtitle;
    }

    static String keyOf(String title, String author) {
        String t = title.replaceAll("\\([^)]*\\)", "").replaceAll("\\[[^]]*]", "");
        return fold(t).replaceAll("[^\\p{L}\\p{N}]", "") + "|" + fold(author).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    static String fold(String s) {
        String n = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private static String names(JSONArray arr) {
        if (arr == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject p = arr.optJSONObject(i);
            if (p == null) continue;
            String n = str(p, "name");
            if (n.isEmpty()) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(n);
        }
        return sb.toString();
    }

    private static String str(JSONObject o, String k) {
        return o.isNull(k) ? "" : o.optString(k, "");
    }

    // ---------------------------------------------------------------- viewing

    static final int SORT_RECENT = 0, SORT_TITLE = 1, SORT_AUTHOR = 2, SORT_LENGTH = 3;

    /** market: a store code, "" for all, "multi" for books in more than one store. */
    List<Book> view(String query, String market, boolean hideFinished, int sort) {
        String q = fold(query == null ? "" : query.trim());
        List<Book> out = new ArrayList<>();
        for (Book b : books) {
            if (!market.isEmpty()) {
                if (market.equals("multi")) {
                    if (distinctMarkets(b) < 2) continue;
                } else if (!b.inMarket(market)) {
                    continue;
                }
            }
            if (hideFinished && b.finished()) continue;
            if (!q.isEmpty()) {
                String hay = b.searchText();
                boolean all = true;
                for (String word : q.split("\\s+")) {
                    if (!hay.contains(word)) {
                        all = false;
                        break;
                    }
                }
                if (!all) continue;
            }
            out.add(b);
        }
        Comparator<Book> cmp;
        switch (sort) {
            case SORT_TITLE:
                cmp = Comparator.comparing(b -> fold(b.title));
                break;
            case SORT_AUTHOR:
                cmp = Comparator.comparing((Book b) -> fold(b.authors)).thenComparing(b -> fold(b.series))
                        .thenComparing(b -> seriesNumber(b.seriesPos));
                break;
            case SORT_LENGTH:
                cmp = Comparator.comparingInt((Book b) -> b.minutes).reversed();
                break;
            default:
                cmp = Comparator.comparing(Book::latestPurchase).reversed();
        }
        Collections.sort(out, cmp);
        return out;
    }

    static int distinctMarkets(Book b) {
        List<String> seen = new ArrayList<>();
        for (Copy c : b.copies) if (!seen.contains(c.market)) seen.add(c.market);
        return seen.size();
    }

    private static double seriesNumber(String s) {
        try {
            return Double.parseDouble(s.replaceAll("[^0-9.]", ""));
        } catch (Exception e) {
            return 9999;
        }
    }

    int multiStoreCount() {
        int n = 0;
        for (Book b : books) if (distinctMarkets(b) > 1) n++;
        return n;
    }

    // ---------------------------------------------------------------- JSON

    String toJson() throws JSONException {
        return toJson(false);
    }

    /** forExport leaves out which sign-in owns each copy. */
    String toJson(boolean forExport) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("app", "ShelfHop");
        root.put("format", FORMAT);
        root.put("synced", synced);
        JSONObject stores = new JSONObject();
        for (Map.Entry<String, Integer> e : perStore.entrySet()) stores.put(e.getKey(), e.getValue());
        root.put("stores", stores);
        JSONArray arr = new JSONArray();
        for (Book b : books) {
            JSONObject o = new JSONObject()
                    .put("title", b.title).put("subtitle", b.subtitle)
                    .put("authors", b.authors).put("narrators", b.narrators)
                    .put("series", b.series).put("seriesPos", b.seriesPos)
                    .put("minutes", b.minutes).put("released", b.released)
                    .put("cover", b.cover).put("language", b.language).put("type", b.type);
            JSONArray copies = new JSONArray();
            for (Copy c : b.copies) {
                JSONObject co = new JSONObject().put("store", c.market).put("asin", c.asin)
                        .put("purchased", c.purchased).put("percent", c.percent)
                        .put("finished", c.finished).put("delivery", c.delivery);
                if (!forExport && !c.account.isEmpty()) co.put("account", c.account);
                copies.put(co);
            }
            o.put("copies", copies);
            arr.put(o);
        }
        root.put("books", arr);
        return root.toString();
    }

    static Library fromJson(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        Library lib = new Library();
        lib.synced = root.optString("synced", "");
        JSONObject stores = root.optJSONObject("stores");
        if (stores != null) {
            for (Market m : Market.ALL) if (stores.has(m.code)) lib.perStore.put(m.code, stores.optInt(m.code));
        }
        JSONArray arr = root.optJSONArray("books");
        if (arr == null) return lib;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Book b = new Book();
            b.title = o.optString("title");
            b.subtitle = o.optString("subtitle");
            b.authors = o.optString("authors");
            b.narrators = o.optString("narrators");
            b.series = o.optString("series");
            b.seriesPos = o.optString("seriesPos");
            b.minutes = o.optInt("minutes");
            b.released = o.optString("released");
            b.cover = o.optString("cover");
            b.language = o.optString("language");
            b.type = o.optString("type");
            JSONArray copies = o.optJSONArray("copies");
            if (copies != null) {
                for (int j = 0; j < copies.length(); j++) {
                    JSONObject c = copies.optJSONObject(j);
                    if (c == null) continue;
                    Copy cp = new Copy();
                    cp.market = c.optString("store", "us");
                    cp.asin = c.optString("asin");
                    cp.purchased = c.optString("purchased");
                    cp.percent = c.optInt("percent");
                    cp.finished = c.optBoolean("finished");
                    cp.delivery = c.optString("delivery");
                    cp.account = c.optString("account");
                    b.copies.add(cp);
                }
            }
            String first = b.authors.contains(",") ? b.authors.substring(0, b.authors.indexOf(',')) : b.authors;
            b.key = keyOf(b.title, first);
            lib.books.add(b);
        }
        return lib;
    }

    /** Asks Amazon's image server for a smaller copy of a cover. */
    static String coverSized(String url, int px) {
        if (url == null) return "";
        return url.replaceAll("\\._SL\\d+_\\.", "._SL" + px + "_.");
    }

    static String length(int minutes) {
        if (minutes <= 0) return "";
        int h = minutes / 60, m = minutes % 60;
        return h > 0 ? h + " h " + m + " min" : m + " min";
    }
}
