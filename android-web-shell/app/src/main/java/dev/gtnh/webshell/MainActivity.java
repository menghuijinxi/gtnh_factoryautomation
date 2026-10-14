package dev.gtnh.webshell;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

/** A distributable browser container with an always available server picker. */
public final class MainActivity extends Activity {
    private static final int INK = Color.rgb(30, 46, 39);
    private static final int MUTED = Color.rgb(99, 118, 108);
    private static final int GREEN = Color.rgb(23, 116, 91);
    private static final int BACKGROUND = Color.rgb(243, 246, 244);
    private static final int FILE_PICKER = 40;
    private static final String STORAGE = "server_registry";

    private SharedPreferences preferences;
    private ServerRegistry registry;
    private LinearLayout root;
    private FrameLayout content;
    private TextView title;
    private TextView subtitle;
    private Button serversButton;
    private ProgressBar progress;
    private WebView webView;
    private View managerView;
    private View errorView;
    private boolean showingServers;
    private boolean mainFrameFailed;
    private ValueCallback<Uri[]> fileCallback;
    private AlertDialog browserDialog;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences(STORAGE, MODE_PRIVATE);
        registry = ServerRegistry.decode(preferences.getString("data", ""));
        buildChrome();
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }
        ServerRegistry.Server selected = registry.selected();
        if (selected == null) showServers();
        else {
            connect(selected, state);
            if (state != null && state.getBoolean("showingServers")) showServers();
        }
    }

    @SuppressWarnings("deprecation")
    private void buildChrome() {
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(Build.VERSION.SDK_INT >= 27 ? BACKGROUND : INK);
        root = column();
        root.setBackgroundColor(BACKGROUND);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        } else {
            root.setFitsSystemWindows(true);
        }
        setContentView(root);

        LinearLayout toolbar = row();
        toolbar.setPadding(dp(14), dp(8), dp(8), dp(8));
        LinearLayout headings = column();
        title = text("GTNH 网页端", 17, INK, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        subtitle = text("服务器列表", 11, MUTED, false);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        headings.addView(title);
        headings.addView(subtitle);
        headings.setOnClickListener(view -> showServers());
        headings.setContentDescription("打开服务器列表");
        toolbar.addView(headings, new LinearLayout.LayoutParams(0, -2, 1));
        serversButton = button("服务器", false);
        serversButton.setOnClickListener(view -> {
            if (showingServers && webView != null) showWeb();
            else showServers();
        });
        toolbar.addView(serversButton);
        Button more = button("⋮", false);
        more.setTextSize(24);
        more.setContentDescription("更多选项");
        more.setOnClickListener(this::showMenu);
        toolbar.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, -2));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(GREEN));
        progress.setVisibility(View.INVISIBLE);
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void showServers() {
        showingServers = true;
        if (managerView != null) content.removeView(managerView);
        if (webView != null) webView.setVisibility(View.GONE);
        if (errorView != null) errorView.setVisibility(View.GONE);
        progress.setVisibility(View.INVISIBLE);
        title.setText(R.string.app_name);
        subtitle.setText("服务器列表");
        serversButton.setText(webView == null ? "服务器" : "返回网页");

        LinearLayout page = column();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout body = column();
        body.setPadding(dp(20), dp(20), dp(20), dp(20));
        scroll.addView(body);
        boolean empty = registry.entries().isEmpty();
        TextView eyebrow = text("YOUR SERVERS", 11, GREEN, true);
        eyebrow.setLetterSpacing(0.14f);
        body.addView(eyebrow);
        TextView heading = text(empty ? "连接你的服务器" : "选择一个服务器", 28, INK, true);
        margin(body, heading, 12, 12);
        TextView intro = text(empty
            ? "先填写网页端网址，即可在这里使用库存、合成与其他网页功能。"
            : "已保存 " + registry.entries().size() + " 个服务器，点击卡片即可切换。", 15, MUTED, false);
        intro.setLineSpacing(dp(4), 1);
        margin(body, intro, 0, 24);

        if (empty) {
            LinearLayout emptyCard = column();
            emptyCard.setPadding(dp(22), dp(28), dp(22), dp(28));
            emptyCard.setBackground(card(Color.WHITE, 18));
            TextView icon = text("＋", 40, GREEN, false);
            emptyCard.addView(icon);
            margin(emptyCard, text("添加第一个服务器", 20, INK, true), 12, 8);
            TextView note = text("没有预设网址。你可以添加多个服务器，之后随时编辑或切换。", 15, MUTED, false);
            note.setLineSpacing(dp(4), 1);
            emptyCard.addView(note);
            emptyCard.setOnClickListener(view -> editServer(null));
            body.addView(emptyCard, new LinearLayout.LayoutParams(-1, -2));
        }

        for (ServerRegistry.Server server : registry.entries()) {
            LinearLayout serverCard = row();
            serverCard.setPadding(dp(18), dp(18), dp(6), dp(18));
            boolean selected = registry.selected() != null && registry.selected().id.equals(server.id);
            GradientDrawable background = card(Color.WHITE, 16);
            if (selected) background.setStroke(dp(2), GREEN);
            serverCard.setBackground(background);
            LinearLayout labels = column();
            labels.addView(text(server.name, 18, INK, true));
            TextView address = text(server.url, 13, MUTED, false);
            address.setMaxLines(3);
            address.setEllipsize(TextUtils.TruncateAt.END);
            margin(labels, address, 6, selected ? 8 : 0);
            if (selected) labels.addView(text("当前服务器", 12, GREEN, true));
            serverCard.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
            serverCard.setOnClickListener(view -> {
                if (selected && webView != null) showWeb();
                else connect(server, null);
            });
            Button actions = button("⋮", false);
            actions.setTextSize(24);
            actions.setContentDescription("管理服务器 " + server.name);
            actions.setOnClickListener(view -> {
                PopupMenu popup = new PopupMenu(this, actions);
                popup.getMenu().add(0, 1, 0, "编辑名称与网址");
                popup.getMenu().add(0, 2, 1, "删除服务器");
                popup.setOnMenuItemClickListener(item -> {
                    if (item.getItemId() == 1) editServer(server);
                    else deleteServer(server);
                    return true;
                });
                popup.show();
            });
            serverCard.addView(actions, new LinearLayout.LayoutParams(dp(48), dp(48)));
            margin(body, serverCard, 0, 12);
        }
        margin(body, text("网址仅保存在本机。登录账号由对应服务器管理。", 12, MUTED, false), 18, 0);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout footer = column();
        footer.setPadding(dp(20), dp(8), dp(20), dp(16));
        Button add = button("＋  添加服务器", true);
        add.setOnClickListener(view -> editServer(null));
        footer.addView(add, new LinearLayout.LayoutParams(-1, dp(52)));
        page.addView(footer);
        managerView = page;
        content.addView(page, new FrameLayout.LayoutParams(-1, -1));
    }

    private void editServer(ServerRegistry.Server existing) {
        LinearLayout form = column();
        form.setPadding(dp(24), dp(10), dp(24), dp(6));
        form.addView(text("服务器名称（可选）", 13, MUTED, false));
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setTextSize(16);
        name.setHint("方便区分不同服务器");
        name.setFilters(new InputFilter[] {new InputFilter.LengthFilter(80)});
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        form.addView(name, new LinearLayout.LayoutParams(-1, dp(52)));
        margin(form, text("网页端网址", 13, MUTED, false), 16, 2);
        EditText address = new EditText(this);
        address.setSingleLine(true);
        address.setTextSize(16);
        address.setHint("域名或 IP，可带端口和路径");
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setFilters(new InputFilter[] {new InputFilter.LengthFilter(4096)});
        form.addView(address, new LinearLayout.LayoutParams(-1, dp(52)));
        margin(form, text("支持 HTTPS / HTTP。不填协议时使用 HTTPS。", 12, MUTED, false), 8, 8);
        if (existing != null) {
            name.setText(existing.name);
            address.setText(existing.url);
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle(existing == null ? "添加服务器" : "编辑服务器")
            .setView(form)
            .setNegativeButton("取消", null)
            .setPositiveButton(existing == null ? "保存并连接" : "保存", null)
            .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                ServerRegistry.Server saved = registry.save(existing == null ? null : existing.id,
                    name.getText().toString(), address.getText().toString());
                boolean reconnect = existing == null || (registry.selected() != null
                    && registry.selected().id.equals(saved.id));
                persist();
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(address.getWindowToken(), 0);
                dialog.dismiss();
                if (reconnect) connect(saved, null);
                else showServers();
            } catch (IllegalArgumentException ex) {
                address.setError(ex.getMessage());
                address.requestFocus();
            }
        }));
        dialog.show();
        if (existing == null) address.requestFocus();
    }

    private void deleteServer(ServerRegistry.Server server) {
        new AlertDialog.Builder(this).setTitle("删除服务器？")
            .setMessage("将从列表移除“" + server.name + "”。之后可以重新添加。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除", (dialog, which) -> {
                boolean active = registry.selected() != null && registry.selected().id.equals(server.id);
                registry.remove(server.id);
                persist();
                if (active) destroyBrowser();
                showServers();
            }).show();
    }

    private void persist() {
        preferences.edit().putString("data", registry.encode()).apply();
    }

    @SuppressLint("SetJavaScriptEnabled")
    @SuppressWarnings("deprecation")
    private void connect(ServerRegistry.Server server, Bundle state) {
        destroyBrowser();
        registry.select(server.id);
        persist();
        try {
            webView = new WebView(this);
        } catch (RuntimeException ex) {
            showServers();
            new AlertDialog.Builder(this).setTitle("无法启动网页组件")
                .setMessage("请在系统中安装或更新 Android System WebView，然后重新打开应用。")
                .setPositiveButton("知道了", null).show();
            return;
        }
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        // A user initiated target=_blank link is presented in the same WebView.
        settings.setSupportMultipleWindows(false);
        settings.setSafeBrowsingEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false);
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
        webView.setWebViewClient(new BrowserClient());
        webView.setWebChromeClient(new BrowserChrome());
        webView.setDownloadListener((url, userAgent, disposition, mimeType, length) ->
            confirmExternal(url, "下载文件", "将在系统浏览器中下载。浏览器可能需要重新登录该服务器。"));
        content.addView(webView, 0, new FrameLayout.LayoutParams(-1, -1));
        showWeb();
        Bundle browserState = state == null ? null : state.getBundle("browser");
        boolean restored = browserState != null && server.id.equals(state.getString("serverId"))
            && webView.restoreState(browserState) != null;
        if (!restored) webView.loadUrl(server.url);
    }

    private void showWeb() {
        if (webView == null) { showServers(); return; }
        showingServers = false;
        if (managerView != null) {
            content.removeView(managerView);
            managerView = null;
        }
        webView.setVisibility(View.VISIBLE);
        if (errorView != null) errorView.setVisibility(View.VISIBLE);
        serversButton.setText("服务器");
        updateHeading();
        progress.setVisibility(!mainFrameFailed && webView.getProgress() < 100 ? View.VISIBLE : View.INVISIBLE);
    }

    private void updateHeading() {
        if (showingServers) return;
        ServerRegistry.Server server = registry.selected();
        title.setText(server == null ? "GTNH 网页端" : server.name);
        String current = webView == null ? null : webView.getUrl();
        String address = current == null && server != null ? server.url : current;
        subtitle.setText(address == null ? "" : address);
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "管理 / 切换服务器");
        menu.getMenu().add(0, 2, 1, "添加服务器");
        if (registry.selected() != null) {
            menu.getMenu().add(0, 3, 2, "编辑当前服务器");
            menu.getMenu().add(0, 4, 3, "刷新网页");
            menu.getMenu().add(0, 5, 4, "回到服务器首页");
            menu.getMenu().add(0, 6, 5, "在系统浏览器打开");
        }
        menu.getMenu().add(0, 7, 6, "清除全部网页登录数据");
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: showServers(); break;
                case 2: editServer(null); break;
                case 3: editServer(registry.selected()); break;
                case 4:
                    if (webView == null) connect(registry.selected(), null);
                    else { showWeb(); clearError(); webView.reload(); }
                    break;
                case 5: connect(registry.selected(), null); break;
                case 6:
                    openExternal(webView == null || webView.getUrl() == null
                        ? registry.selected().url : webView.getUrl());
                    break;
                case 7: clearBrowserData(); break;
                default: return false;
            }
            return true;
        });
        menu.show();
    }

    private void clearBrowserData() {
        new AlertDialog.Builder(this).setTitle("清除全部网页登录数据？")
            .setMessage("将退出所有服务器的网页账号，并清除网页缓存和本地数据。服务器列表会保留。")
            .setNegativeButton("取消", null)
            .setPositiveButton("清除", (dialog, which) -> {
                if (webView != null) {
                    webView.stopLoading();
                    webView.clearCache(true);
                    webView.clearFormData();
                }
                destroyBrowser();
                showServers();
                serversButton.setEnabled(false);
                CookieManager.getInstance().removeAllCookies(done -> {
                    CookieManager.getInstance().flush();
                    android.webkit.WebStorage.getInstance().deleteAllData();
                    serversButton.setEnabled(true);
                    toast("已清除网页登录数据");
                });
            }).show();
    }

    private void confirmExternal(String url, String heading, String message) {
        if (!isWebUrl(url)) { toast("仅支持 HTTP / HTTPS 网页链接"); return; }
        new AlertDialog.Builder(this).setTitle(heading).setMessage(message)
            .setNegativeButton("取消", null)
            .setPositiveButton("打开", (dialog, which) -> openExternal(url)).show();
    }

    private void openExternal(String url) {
        if (!isWebUrl(url)) { toast("仅支持 HTTP / HTTPS 网页链接"); return; }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException ex) {
            toast("没有可用的系统浏览器");
        }
    }

    private static boolean isWebUrl(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
            && uri.getHost() != null && uri.getUserInfo() == null;
    }

    private void showError(String heading, String detail) {
        if (webView == null) return;
        mainFrameFailed = true;
        clearErrorView();
        progress.setVisibility(View.INVISIBLE);
        LinearLayout panel = column();
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(dp(26), dp(24), dp(26), dp(24));
        panel.setBackgroundColor(BACKGROUND);
        margin(panel, text(heading, 23, INK, true), 0, 14);
        TextView explanation = text(detail, 15, MUTED, false);
        explanation.setGravity(Gravity.CENTER);
        explanation.setLineSpacing(dp(4), 1);
        margin(panel, explanation, 0, 24);
        Button retry = button("重新连接", true);
        retry.setOnClickListener(view -> {
            clearError();
            if (webView != null) webView.reload();
        });
        panel.addView(retry, new LinearLayout.LayoutParams(-1, dp(50)));
        Button choose = button("编辑网址 / 切换服务器", false);
        choose.setOnClickListener(view -> showServers());
        margin(panel, choose, 12, 0);
        errorView = panel;
        panel.setVisibility(showingServers ? View.GONE : View.VISIBLE);
        content.addView(panel, new FrameLayout.LayoutParams(-1, -1));
    }

    private void clearErrorView() {
        if (errorView != null) content.removeView(errorView);
        errorView = null;
    }

    private void clearError() {
        mainFrameFailed = false;
        clearErrorView();
    }

    private void destroyBrowser() {
        cancelFilePicker();
        if (browserDialog != null) { browserDialog.dismiss(); browserDialog = null; }
        clearError();
        if (webView == null) return;
        webView.stopLoading();
        content.removeView(webView);
        webView.setWebChromeClient(null);
        webView.setWebViewClient(new WebViewClient());
        webView.destroy();
        webView = null;
        CookieManager.getInstance().flush();
    }

    private void cancelFilePicker() {
        if (fileCallback != null) fileCallback.onReceiveValue(null);
        fileCallback = null;
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != FILE_PICKER || fileCallback == null) return;
        Uri[] uris = WebChromeClient.FileChooserParams.parseResult(result, data);
        if (uris != null) {
            for (Uri uri : uris) {
                if (uri == null || !"content".equals(uri.getScheme())) { uris = null; break; }
            }
        }
        fileCallback.onReceiveValue(uris);
        fileCallback = null;
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("showingServers", showingServers);
        if (webView != null && registry.selected() != null && !mainFrameFailed) {
            Bundle browser = new Bundle();
            webView.saveState(browser);
            state.putBundle("browser", browser);
            state.putString("serverId", registry.selected().id);
        }
    }

    @Override
    protected void onPause() {
        if (webView != null) webView.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override
    protected void onDestroy() {
        destroyBrowser();
        super.onDestroy();
    }

    @Override
    // API 33+ uses the OnBackInvokedCallback registered in onCreate; this is the API 26-32 path.
    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    public void onBackPressed() { handleBack(); }

    private void handleBack() {
        if (showingServers) {
            if (webView != null) showWeb();
            else finish();
        } else if (webView != null && !mainFrameFailed && webView.canGoBack()) {
            clearError();
            webView.goBack();
        } else showServers();
    }

    private final class BrowserClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if (view != webView) return true;
            if (isWebUrl(request.getUrl().toString())) {
                if (request.isForMainFrame()) clearError();
                return false;
            }
            if (request.isForMainFrame()) toast("此链接类型不能在应用内打开");
            return true;
        }

        @Override
        public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
            if (view != webView) return;
            // HTTP/SSL errors may be delivered before this callback; do not erase them here.
            if (!showingServers && !mainFrameFailed) progress.setVisibility(View.VISIBLE);
            updateHeading();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (view != webView) return;
            progress.setVisibility(View.INVISIBLE);
            updateHeading();
            CookieManager.getInstance().flush();
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (view == webView && request.isForMainFrame()) {
                showError("暂时无法连接", "请检查网络、服务器状态、网址和端口。你也可以切换到其他服务器。");
            }
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
            if (view == webView && request.isForMainFrame() && response.getStatusCode() >= 400) {
                showError("服务器返回 " + response.getStatusCode(), "请检查网页入口路径，或稍后重试。");
            }
        }

        @Override
        @SuppressLint("WebViewClientOnReceivedSslError")
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            // User-requested compatibility: accept certificate errors in the active browser only.
            // Encryption remains enabled, but the certificate no longer authenticates the server.
            if (view == webView) handler.proceed();
            else handler.cancel();
        }

        @Override
        public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
            if (view == webView) {
                destroyBrowser();
                showServers();
                toast("网页组件已停止，请重新选择服务器");
            }
            return true;
        }
    }

    private final class BrowserChrome extends WebChromeClient {
        @Override
        public void onProgressChanged(WebView view, int value) {
            if (view != webView) return;
            progress.setProgress(value);
            progress.setVisibility(showingServers || mainFrameFailed || value == 100 ? View.INVISIBLE : View.VISIBLE);
        }

        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams parameters) {
            if (view != webView) { callback.onReceiveValue(null); return true; }
            cancelFilePicker();
            fileCallback = callback;
            try {
                startActivityForResult(parameters.createIntent(), FILE_PICKER);
            } catch (ActivityNotFoundException ex) {
                cancelFilePicker();
                toast("没有可用的文件选择器");
            }
            return true;
        }

        @Override
        public boolean onJsAlert(WebView view, String url, String message, android.webkit.JsResult result) {
            browserDialog = new AlertDialog.Builder(MainActivity.this).setTitle("网页提示")
                .setMessage(message).setPositiveButton("确定", (dialog, which) -> result.confirm())
                .setOnCancelListener(dialog -> result.cancel()).create();
            browserDialog.show();
            return true;
        }

        @Override
        public boolean onJsConfirm(WebView view, String url, String message, android.webkit.JsResult result) {
            browserDialog = new AlertDialog.Builder(MainActivity.this).setTitle("网页确认")
                .setMessage(message).setPositiveButton("确定", (dialog, which) -> result.confirm())
                .setNegativeButton("取消", (dialog, which) -> result.cancel())
                .setOnCancelListener(dialog -> result.cancel()).create();
            browserDialog.show();
            return true;
        }
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(null, Typeface.BOLD);
        return view;
    }

    private Button button(String value, boolean primary) {
        Button view = new Button(this);
        view.setText(value);
        view.setAllCaps(false);
        view.setTextSize(14);
        view.setTextColor(primary ? Color.WHITE : GREEN);
        view.setMinWidth(0);
        view.setMinimumWidth(0);
        view.setPadding(dp(12), 0, dp(12), 0);
        view.setStateListAnimator(null);
        view.setElevation(0);
        view.setBackground(new RippleDrawable(
            ColorStateList.valueOf(primary ? 0x24ffffff : 0x1817745b),
            card(primary ? GREEN : Color.TRANSPARENT, 12), card(Color.WHITE, 12)));
        return view;
    }

    private GradientDrawable card(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private void margin(LinearLayout parent, View view, int top, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, -2);
        params.setMargins(0, dp(top), 0, dp(bottom));
        parent.addView(view, params);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void toast(String value) { Toast.makeText(this, value, Toast.LENGTH_SHORT).show(); }
}
