package app.shelfhop;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Collections;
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
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(buildResumeBar());
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUserAgentString(DESKTOP_UA);
        // Lay the page out at the screen's own width (like a narrow browser window),
        // portrait or landscape, instead of shrinking a computer-sized page.
        s.setUseWideViewPort(false);
        s.setLoadWithOverviewMode(false);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportMultipleWindows(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                armAutoResume();
            }
        });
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
        resumeBar.setVisibility(View.GONE);
        new Thread(() -> prepareCookies(m, account)).start();
        new Thread(() -> fetchPosition(m, asin, account)).start();
    }

    // ---------------------------------------------------------------- resume

    private LinearLayout resumeBar;
    private TextView resumeText;
    private long resumeMs;

    private View buildResumeBar() {
        float dp = getResources().getDisplayMetrics().density;
        resumeBar = new LinearLayout(this);
        resumeBar.setOrientation(LinearLayout.HORIZONTAL);
        resumeBar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = (int) (12 * dp);
        resumeBar.setPadding(pad, (int) (4 * dp), (int) (4 * dp), (int) (4 * dp));
        resumeBar.setBackgroundColor(0x337C5CFF);
        resumeText = new TextView(this);
        resumeText.setTextSize(14);
        resumeBar.addView(resumeText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button jump = new Button(this, null, android.R.attr.borderlessButtonStyle);
        jump.setText(R.string.jump_there);
        jump.setAllCaps(false);
        jump.setTextColor(MainActivity.ACCENT);
        jump.setMinHeight((int) (48 * dp));
        jump.setOnClickListener(v -> jump());
        resumeBar.addView(jump);
        resumeBar.setVisibility(View.GONE);
        return resumeBar;
    }

    /** Asks Audible where this book was left, on any device. */
    private void fetchPosition(Market m, String asin, String serial) {
        try {
            Vault vault = new Vault(this);
            List<Audible.Account> accounts = vault.accounts();
            Audible.Account a = Audible.accountFor(accounts, serial);
            if (a == null) return;
            Audible.Position p = Audible.lastPositions(a, m, Collections.singletonList(asin)).get(asin);
            if (p == null || p.ms < 5000) return;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (isFinishing()) return;
                resumeMs = p.ms;
                resumeText.setText(getString(R.string.last_position, Audible.clock(p.ms)));
                resumeBar.setVisibility(View.VISIBLE);
                armAutoResume();
            });
        } catch (Exception ignored) {
            // No saved position, or Audible didn't answer: the player works as before.
        }
    }

    /**
     * The first time the player starts playing near the beginning, moves it to the spot
     * Audible saved (from the Audible app or any other device). Only moves forward, and
     * only if it's more than 30 seconds behind, so a deliberate restart isn't undone twice.
     */
    private void armAutoResume() {
        if (resumeMs < 5000) return;
        double t = resumeMs / 1000.0;
        String js = "(function(t){if(window.__shelfhopResume===t)return;window.__shelfhopResume=t;"
                + "var done=false;document.addEventListener('play',function(e){var a=e.target;"
                + "if(done||!a||a.currentTime===undefined)return;done=true;"
                + "if(a.currentTime<t-30){try{a.currentTime=t;}catch(x){}}},true);})(" + t + ")";
        web.evaluateJavascript(js, null);
    }

    /**
     * Moves Audible's player to the saved spot. The player has to be playing (or at least
     * loaded) for its audio element to exist, so this asks the user to press play first.
     */
    private void jump() {
        double seconds = resumeMs / 1000.0;
        String js = "(function(t){var n=0;document.querySelectorAll('audio,video').forEach(function(e){"
                + "try{e.currentTime=t;n++;}catch(x){}});return n;})(" + seconds + ")";
        web.evaluateJavascript(js, result -> {
            if ("0".equals(result) || result == null || "null".equals(result)) {
                Toast.makeText(this, R.string.jump_press_play, Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, getString(R.string.jumped, Audible.clock(resumeMs)), Toast.LENGTH_SHORT).show();
                resumeBar.setVisibility(View.GONE);
            }
        });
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
