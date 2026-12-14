package app.shelfhop;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.List;
import java.util.Map;

/**
 * Audible's own web player for one book, inside ShelfHop. The audio, its copy
 * protection and the listening position all stay with Audible's player; ShelfHop
 * only opens the right country's player for the right book.
 */
public class PlayerActivity extends Activity {
    static final String EXTRA_MARKET = "market";
    static final String EXTRA_ASIN = "asin";
    static final String EXTRA_DELIVERY = "delivery";
    static final String EXTRA_TITLE = "title";
    static final String EXTRA_ACCOUNT = "account";

    // Audible's web player is made for computers; phones get sent to the app instead.
    static final String DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private WebView web;
    private String playerUrl;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUserAgentString(DESKTOP_UA);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                // Audible's player may use protected (DRM) playback, which the browser
                // engine asks permission for. Allow only that, and only for Audible.
                String host = request.getOrigin() == null ? "" : request.getOrigin().getHost();
                boolean audible = host != null && host.contains(".audible.");
                for (String r : request.getResources()) {
                    if (!PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(r) || !audible) {
                        request.deny();
                        return;
                    }
                }
                request.grant(request.getResources());
            }
        });
        open(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // From the notification: just come back. From the library: switch book.
        if (intent.getStringExtra(EXTRA_ASIN) != null) {
            setIntent(intent);
            open(intent);
        }
    }

    private void open(Intent intent) {
        String asin = intent.getStringExtra(EXTRA_ASIN);
        if (asin == null) {
            finish();
            return;
        }
        Market m = Market.byCode(intent.getStringExtra(EXTRA_MARKET));
        playerUrl = m.playerUrl(asin, intent.getStringExtra(EXTRA_DELIVERY));
        String title = intent.getStringExtra(EXTRA_TITLE);
        setTitle(title == null ? getString(R.string.app_name) : title);
        PlaybackService.start(this, title);
        String account = intent.getStringExtra(EXTRA_ACCOUNT);
        new Thread(() -> prepareCookies(m, account)).start();
    }

    /** Signs the web player in with the same account, so it opens straight away. Best effort. */
    private void prepareCookies(Market m, String preferred) {
        Vault vault = new Vault(this);
        String stamp = "cookies_" + m.code;
        long last = Long.parseLong(vault.getString(stamp, "0"));
        if (System.currentTimeMillis() - last > 6 * 3600_000L) {
            List<Audible.Account> accounts = vault.accounts();
            for (Audible.Account a : accounts) {
                if (preferred != null && !preferred.equals(a.serial)) continue;
                try {
                    Map<String, List<String>> cookies = Audible.websiteCookies(a, m);
                    CookieManager cm = CookieManager.getInstance();
                    for (Map.Entry<String, List<String>> e : cookies.entrySet()) {
                        String host = e.getKey().startsWith(".") ? "www" + e.getKey() : e.getKey();
                        for (String c : e.getValue()) cm.setCookie("https://" + host, c);
                    }
                    cm.flush();
                    vault.putString(stamp, String.valueOf(System.currentTimeMillis()));
                    break;
                } catch (Exception ignored) {
                    // The player page will ask the user to sign in instead.
                }
            }
        }
        new Handler(Looper.getMainLooper()).post(() -> {
            if (!isFinishing()) web.loadUrl(playerUrl);
        });
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        PlaybackService.stop(this);
        web.setVisibility(View.GONE);
        web.loadUrl("about:blank");
        web.destroy();
        super.onDestroy();
    }
}
