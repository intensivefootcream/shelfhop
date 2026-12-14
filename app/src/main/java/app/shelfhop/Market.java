package app.shelfhop;

/**
 * The Audible country stores ("marketplaces"). One Audible/Amazon sign-in works
 * for all of them, so ShelfHop simply asks each store for its part of the library.
 */
final class Market {
    final String code;     // our short code, also used in the export file
    final String domain;   // top-level domain: audible.<domain>, amazon.<domain>
    final String id;       // Amazon marketplace id
    final String name;
    final String flag;

    private Market(String code, String domain, String id, String name, String flag) {
        this.code = code;
        this.domain = domain;
        this.id = id;
        this.name = name;
        this.flag = flag;
    }

    static final Market[] ALL = {
            new Market("us", "com", "AF2M0KC94RCEA", "United States", "🇺🇸"),
            new Market("uk", "co.uk", "A2I9A3Q2GNFNGQ", "United Kingdom", "🇬🇧"),
            new Market("ca", "ca", "A2CQZ5RBY40XE", "Canada", "🇨🇦"),
            new Market("au", "com.au", "AN7EY7DTAW63G", "Australia", "🇦🇺"),
            new Market("de", "de", "AN7V1F1VY261K", "Germany", "🇩🇪"),
            new Market("fr", "fr", "A2728XDNODOQ8T", "France", "🇫🇷"),
            new Market("it", "it", "A2N7FU2W2BU2ZC", "Italy", "🇮🇹"),
            new Market("es", "es", "ALMIKO4SZCSAR", "Spain", "🇪🇸"),
            new Market("in", "in", "AJO3FBRUE6J4S", "India", "🇮🇳"),
            new Market("jp", "co.jp", "A1QAP3MOU4173J", "Japan", "🇯🇵"),
            new Market("br", "com.br", "A10J1VAYUDTYRN", "Brazil", "🇧🇷"),
    };

    static Market byCode(String code) {
        for (Market m : ALL) if (m.code.equals(code)) return m;
        return ALL[0];
    }

    String label() {
        return flag + " " + name;
    }

    String apiBase() {
        return "https://api.audible." + domain;
    }

    /** The official Audible web player for one title, in this store. */
    String playerUrl(String asin, String deliveryType) {
        return "https://www.audible." + domain + "/webplayer?asin=" + asin
                + "&contentDeliveryType=" + (deliveryType == null || deliveryType.isEmpty()
                        ? "Unknown" : deliveryType)
                + "&initialCPLaunch=true&isSample=false&overrideLph=false";
    }

    String storePage(String asin) {
        return "https://www.audible." + domain + "/pd/" + asin;
    }

    String libraryPage() {
        return "https://www.audible." + domain + "/library/titles";
    }
}
