package de.madtreasures.cliphafen;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.Collections;

/** A guest-only, non-exported first-party page. No account sign-in, script bridge or browser import. */
public final class GuestActivity extends ComponentActivity {
    private WebView page;
    private String video;

    static boolean permitted(Uri uri) {
        if (!"https".equals(uri.getScheme()) || uri.getUserInfo() != null || uri.getPort() != -1) return false;
        String host = uri.getHost();
        return "www.youtube.com".equals(host) || "m.youtube.com".equals(host)
                || "youtube.com".equals(host) || "consent.youtube.com".equals(host)
                || "consent.google.com".equals(host)
                || (("google.com".equals(host) || "www.google.com".equals(host))
                && uri.getPath() != null && uri.getPath().startsWith("/sorry/"));
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        video = getIntent().getDataString();
        if (video == null || !VideoLink.parse(video).equals(Collections.singletonList(video))) {
            finish();
            return;
        }
        try {
            setContentView(R.layout.guest);
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, R.string.open_error, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.guest_root), (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        page = findViewById(R.id.guest_page);
        Button retry = findViewById(R.id.guest_start);
        TextView host = findViewById(R.id.guest_host);
        findViewById(R.id.guest_cancel).setOnClickListener(v -> finish());
        page.getSettings().setAllowFileAccess(false);
        page.getSettings().setAllowContentAccess(false);
        page.getSettings().setDomStorageEnabled(true);
        page.getSettings().setJavaScriptEnabled(true);
        CookieManager manager = CookieManager.getInstance();
        manager.setAcceptThirdPartyCookies(page, false);
        page.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame() || permitted(request.getUrl())) return false;
                Toast.makeText(GuestActivity.this, R.string.guest_blocked, Toast.LENGTH_LONG).show();
                return true;
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                if (!permitted(Uri.parse(url))) { view.stopLoading(); return; }
                host.setText(Uri.parse(url).getHost());
                retry.setEnabled(false);
            }
            @Override public void onPageFinished(WebView view, String url) {
                retry.setEnabled(permitted(Uri.parse(url)) && VideoLink.parse(url).contains(video));
            }
        });
        retry.setOnClickListener(v -> {
            if (!GuestSession.prepare(video, manager.getCookie("https://www.youtube.com/"))) {
                Toast.makeText(this, R.string.guest_missing, Toast.LENGTH_LONG).show();
                return;
            }
            try {
                DownloadService.enqueue(this, Collections.singletonList(video), getIntent().getIntExtra("quality", 0));
                finish();
            } catch (IllegalStateException | SecurityException error) {
                GuestSession.clear();
                Toast.makeText(this, R.string.service_error, Toast.LENGTH_LONG).show();
            }
        });
        page.loadUrl(video);
    }

    @Override protected void onDestroy() {
        if (page != null) {
            page.stopLoading();
            page.destroy();
        }
        super.onDestroy();
    }
}
