package app.shelfhop;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.List;

/**
 * Shows Amazon's own sign-in page. ShelfHop never sees the password: it only picks up
 * the one-time code from the address Amazon sends the browser to afterwards.
 */
public class SignInActivity extends Activity {
    static final String EXTRA_MARKET = "market";
    static final String IPHONE_UA = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) "
            + "AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148";

    private Audible.Login login;
    private WebView web;
    private View busy;
    private TextView busyText;
    private boolean done;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Market market = Market.byCode(getIntent().getStringExtra(EXTRA_MARKET));
        login = Audible.startLogin(market);
        setTitle(getString(R.string.signin_title, market.label()));

        FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web);

        LinearLayout overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setGravity(Gravity.CENTER);
        overlay.setBackgroundColor(0xEE000000);
        overlay.addView(new ProgressBar(this));
        busyText = new TextView(this);
        busyText.setTextColor(0xFFFFFFFF);
        busyText.setTextSize(17);
        busyText.setGravity(Gravity.CENTER);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        busyText.setPadding(pad, pad, pad, pad);
        busyText.setText(R.string.signin_loading);
        overlay.addView(busyText);
        busy = overlay;
        root.addView(overlay);
        setContentView(root);

        // Start from a clean slate so the right account signs in.
        CookieManager cm = CookieManager.getInstance();
        cm.removeAllCookies(ok -> start());
    }

    private void start() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);   // Amazon's sign-in page needs it (captcha, passkeys, 2-step)
        s.setDomStorageEnabled(true);
        s.setUserAgentString(IPHONE_UA);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return check(r.getUrl().toString());
            }

            @Override
            public void onPageStarted(WebView v, String url, Bitmap icon) {
                check(url);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (!done) busy.setVisibility(View.GONE);
            }
        });
        web.loadUrl(login.url);
    }

    private boolean check(String url) {
        if (done) return true;
        String code = Audible.codeFromUrl(url);
        if (code == null) return false;
        done = true;
        web.stopLoading();
        busy.setVisibility(View.VISIBLE);
        busyText.setText(R.string.signin_registering);
        new Thread(() -> finishSignIn(code)).start();
        return true;
    }

    private void finishSignIn(String code) {
        Handler ui = new Handler(Looper.getMainLooper());
        try {
            Audible.Account a = Audible.register(login, code);
            Vault vault = new Vault(this);
            List<Audible.Account> list = vault.accounts();
            list.add(a);
            vault.saveAccounts(list);
            ui.post(() -> {
                setResult(RESULT_OK);
                finish();
            });
        } catch (Exception e) {
            ui.post(() -> {
                busyText.setText(getString(R.string.signin_failed, String.valueOf(e.getMessage())));
                busy.setOnClickListener(v -> finish());
            });
        }
    }

    @Override
    public void onBackPressed() {
        if (!done && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }
}
