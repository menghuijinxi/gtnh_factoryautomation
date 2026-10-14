package dev.gtnh.webshell;

import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.webkit.WebView;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Enumeration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;

/** Device tests use a loopback fixture only, never a real server or player account. */
public final class ShellSmokeInstrumentation extends Instrumentation {
    private MainActivity activity;
    private int assertions;
    private String mixedScriptUrl;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        new Thread(this::runChecks, "web-shell-smoke").start();
    }

    private void runChecks() {
        Bundle report = new Bundle();
        try (ServerSocket fixture = new ServerSocket(0, 16, InetAddress.getByName("0.0.0.0"));
             SSLServerSocket tlsFixture = createTlsFixture()) {
            Thread http = new Thread(() -> serve(fixture), "web-shell-test-http");
            http.setDaemon(true);
            http.start();
            mixedScriptUrl = "http://" + deviceIpv4() + ":" + fixture.getLocalPort() + "/mixed.js";
            Thread https = new Thread(() -> serve(tlsFixture), "web-shell-test-https");
            https.setDaemon(true);
            https.start();
            String base = "http://127.0.0.1:" + fixture.getLocalPort();
            getTargetContext().getSharedPreferences("server_registry", 0).edit().clear().commit();
            launch();
            awaitText("连接你的服务器");
            check(findWeb() == null, "fresh install must not load any URL");
            screenshot("01-first-launch.png");

            clickText("＋  添加服务器");
            awaitText("保存并连接");
            fillDialog("一号测试服", base + "/a");
            clickAccessible("保存并连接");
            awaitPage("Test A");
            screenshot("02-webview.png");
            javascript("localStorage.setItem('smoke', 'remembered'); document.cookie='fixture=alive; path=/'");
            // A real link activation creates browser history; script redirects may be skipped by Chromium.
            tapWebLink();
            awaitPage("Test A Next");
            long historyDeadline = SystemClock.uptimeMillis() + 5000;
            while (!canGoBack() && SystemClock.uptimeMillis() < historyDeadline) SystemClock.sleep(100);
            check(canGoBack(), "navigation commits a back history entry; history=" + javascript("history.length"));
            runOnMainSync(() -> activity.onBackPressed());
            awaitPage("Test A");

            clickText("服务器");
            awaitText("选择一个服务器");
            clickText("＋  添加服务器");
            awaitText("保存并连接");
            fillDialog("二号测试服", base + "/b");
            clickAccessible("保存并连接");
            awaitPage("Test B");
            check(!canGoBack(), "switch must clear previous server history");
            clickText("服务器");
            awaitText("一号测试服");
            screenshot("03-servers.png");
            runOnMainSync(() -> ((View) findText("一号测试服").getParent().getParent()).performClick());
            awaitPage("Test A");
            check(javascript("localStorage.getItem('smoke')").equals("\"remembered\""), "web storage survives switch");
            check(javascript("document.cookie.includes('fixture=alive')").equals("true"), "cookie survives switch");

            runOnMainSync(() -> findDescription("更多选项").performClick());
            clickAccessible("编辑当前服务器");
            awaitText("保存");
            fillDialog("一号改名", base + "/renamed");
            clickAccessible("保存");
            awaitPage("Test Renamed");
            awaitText("一号改名");

            // Exercise persistence through a complete Activity shutdown and new launch.
            runOnMainSync(() -> activity.finish());
            waitForIdleSync();
            launch();
            awaitPage("Test Renamed");
            awaitText("一号改名");

            runOnMainSync(() -> findDescription("更多选项").performClick());
            clickAccessible("编辑当前服务器");
            awaitText("保存");
            fillDialog("一号改名", base + "/unavailable");
            clickAccessible("保存");
            awaitText("服务器返回 503");
            screenshot("04-connection-error.png");
            clickText("编辑网址 / 切换服务器");
            awaitText("选择一个服务器");
            runOnMainSync(() -> ((View) findText("二号测试服").getParent().getParent()).performClick());
            awaitPage("Test B");

            // The active server can be removed without automatically opening a different one.
            clickText("服务器");
            runOnMainSync(() -> findDescription("管理服务器 二号测试服").performClick());
            clickAccessible("删除服务器");
            awaitText("删除");
            clickAccessible("删除");
            awaitText("选择一个服务器");
            check(findWeb() == null, "deleting current server destroys browser");
            check(findText("二号测试服") == null, "deleted entry is absent");
            ServerRegistry stored = ServerRegistry.decode(getTargetContext()
                .getSharedPreferences("server_registry", 0).getString("data", ""));
            check(stored.selected() == null, "deleting active server clears saved selection");
            check(stored.entries().size() == 1, "other saved server is retained");

            // The fixture certificate is self-signed, expired and issued to a different hostname.
            clickText("＋  添加服务器");
            awaitText("保存并连接");
            fillDialog("HTTPS 证书测试", "https://127.0.0.1:" + tlsFixture.getLocalPort() + "/tls");
            clickAccessible("保存并连接");
            awaitPage("TLS Test");
            awaitJavascriptTrue("window.tlsFetchLoaded", "HTTPS fetch accepts the fixture certificate");
            awaitJavascriptTrue("window.mixedLoaded", "HTTPS page loads HTTP script from a non-loopback origin");
            screenshot("05-https-certificate.png");
            clickText("服务器");
            awaitText("选择一个服务器");
            awaitText("HTTPS 证书测试");

            report.putString("stream", "PASS: " + assertions + " device assertions; first launch, WebView, "
                + "history, cookies, storage, server switching, editing, restart, HTTP failure, deletion, "
                + "expired/self-signed/mismatched HTTPS certificate, HTTPS fetch, HTTP mixed content.\n");
            report.putString("result", "PASS");
            finish(-1, report);
        } catch (Throwable ex) {
            try { screenshot("failure.png"); } catch (Exception ignored) { }
            report.putString("stream", "FAIL after " + assertions + " assertions: " + android.util.Log.getStackTraceString(ex));
            report.putString("result", "FAIL");
            finish(0, report);
        }
    }

    private void launch() {
        Intent intent = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(
            getTargetContext().getPackageName(), MainActivity.class.getName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity = (MainActivity) startActivitySync(intent);
        waitForIdleSync();
    }

    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        assertions++;
    }

    private void awaitText(String text) {
        long deadline = SystemClock.uptimeMillis() + 15000;
        while (SystemClock.uptimeMillis() < deadline) {
            if (findText(text) != null || accessibleText(text) != null) { assertions++; return; }
            SystemClock.sleep(100);
        }
        throw new AssertionError("Missing UI text: " + text);
    }

    private void awaitPage(String title) throws Exception {
        long deadline = SystemClock.uptimeMillis() + 20000;
        while (SystemClock.uptimeMillis() < deadline) {
            if (findWeb() != null && javascript("document.title").equals("\"" + title + "\"")) {
                AtomicReference<Integer> progress = new AtomicReference<>(0);
                runOnMainSync(() -> progress.set(findWeb().getProgress()));
                if (progress.get() < 100 || !javascript("document.readyState").equals("\"complete\"")) {
                    SystemClock.sleep(100);
                    continue;
                }
                assertions++;
                return;
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("Missing web page: " + title);
    }

    private String javascript(String source) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> value = new AtomicReference<>();
        runOnMainSync(() -> {
            WebView browser = findWeb();
            if (browser == null) { done.countDown(); return; }
            browser.evaluateJavascript(source, result -> { value.set(result); done.countDown(); });
        });
        if (!done.await(5, TimeUnit.SECONDS)) throw new AssertionError("JavaScript callback timed out");
        return value.get() == null ? "" : value.get();
    }

    private void awaitJavascriptTrue(String expression, String message) throws Exception {
        long deadline = SystemClock.uptimeMillis() + 15000;
        while (SystemClock.uptimeMillis() < deadline) {
            if (javascript(expression).equals("true")) { assertions++; return; }
            SystemClock.sleep(100);
        }
        throw new AssertionError(message);
    }

    private SSLServerSocket createTlsFixture() throws Exception {
        KeyStore store = KeyStore.getInstance("PKCS12");
        char[] password = "web-shell-test-only".toCharArray();
        try (java.io.InputStream input = getContext().getAssets().open("invalid-test-certificate.p12")) {
            store.load(input, password);
        }
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, password);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keys.getKeyManagers(), null, null);
        return (SSLServerSocket) context.getServerSocketFactory().createServerSocket(
            0, 16, InetAddress.getByName("127.0.0.1"));
    }

    private String deviceIpv4() throws Exception {
        Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
        while (interfaces.hasMoreElements()) {
            Enumeration<InetAddress> addresses = interfaces.nextElement().getInetAddresses();
            while (addresses.hasMoreElements()) {
                InetAddress address = addresses.nextElement();
                if (address instanceof Inet4Address && !address.isLoopbackAddress()) return address.getHostAddress();
            }
        }
        throw new AssertionError("Emulator has no non-loopback IPv4 for the mixed-content test");
    }

    private boolean canGoBack() {
        AtomicReference<Boolean> value = new AtomicReference<>(false);
        runOnMainSync(() -> value.set(findWeb().canGoBack()));
        return value.get();
    }

    private void tapWebLink() throws Exception {
        org.json.JSONArray center = new org.json.JSONArray(javascript(
            "(()=>{const r=document.querySelector('a').getBoundingClientRect();return [r.x+r.width/2,r.y+r.height/2]})()"));
        int[] offset = new int[2];
        runOnMainSync(() -> findWeb().getLocationOnScreen(offset));
        float density = getTargetContext().getResources().getDisplayMetrics().density;
        float x = offset[0] + (float) center.getDouble(0) * density;
        float y = offset[1] + (float) center.getDouble(1) * density;
        long now = SystemClock.uptimeMillis();
        android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
            android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 50,
            android.view.MotionEvent.ACTION_UP, x, y, 0);
        sendPointerSync(down);
        sendPointerSync(up);
        down.recycle();
        up.recycle();
    }

    private void clickText(String text) {
        awaitText(text);
        runOnMainSync(() -> {
            View view = findText(text);
            if (view == null || !view.performClick()) throw new AssertionError("Cannot click " + text);
        });
        waitForIdleSync();
    }

    private void clickAccessible(String text) {
        long deadline = SystemClock.uptimeMillis() + 10000;
        while (SystemClock.uptimeMillis() < deadline) {
            AccessibilityNodeInfo node = accessibleText(text);
            if (node != null) {
                android.graphics.Rect bounds = new android.graphics.Rect();
                node.getBoundsInScreen(bounds);
                if (bounds.isEmpty()) { SystemClock.sleep(100); continue; }
                long now = SystemClock.uptimeMillis();
                android.view.MotionEvent down = android.view.MotionEvent.obtain(now, now,
                    android.view.MotionEvent.ACTION_DOWN, bounds.centerX(), bounds.centerY(), 0);
                android.view.MotionEvent up = android.view.MotionEvent.obtain(now, now + 50,
                    android.view.MotionEvent.ACTION_UP, bounds.centerX(), bounds.centerY(), 0);
                sendPointerSync(down);
                sendPointerSync(up);
                down.recycle();
                up.recycle();
                waitForIdleSync();
                return;
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("Cannot click popup/dialog: " + text);
    }

    private void fillDialog(String name, String url) {
        AccessibilityNodeInfo active = getUiAutomation().getRootInActiveWindow();
        List<AccessibilityNodeInfo> edits = new ArrayList<>();
        collectEdits(active, edits);
        check(edits.size() == 2, "server dialog has name and URL fields");
        setText(edits.get(0), name);
        setText(edits.get(1), url);
    }

    private void setText(AccessibilityNodeInfo node, String value) {
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        check(node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args), "input accepts text");
    }

    private void collectEdits(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> edits) {
        if (node == null) return;
        if ("android.widget.EditText".contentEquals(node.getClassName())) edits.add(node);
        for (int index = 0; index < node.getChildCount(); index++) collectEdits(node.getChild(index), edits);
    }

    private AccessibilityNodeInfo accessibleText(String value) {
        AccessibilityNodeInfo root = getUiAutomation().getRootInActiveWindow();
        if (root == null) return null;
        for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(value)) {
            if (value.contentEquals(node.getText() == null ? "" : node.getText())) return node;
        }
        return null;
    }

    private TextView findText(String value) {
        return (TextView) find(activity.getWindow().getDecorView(), view ->
            view instanceof TextView && value.contentEquals(((TextView) view).getText()));
    }
    private View findDescription(String value) {
        return find(activity.getWindow().getDecorView(), view -> value.contentEquals(
            view.getContentDescription() == null ? "" : view.getContentDescription()));
    }
    private WebView findWeb() {
        return (WebView) find(activity.getWindow().getDecorView(), view -> view instanceof WebView);
    }
    private interface Match { boolean test(View view); }
    private View find(View view, Match match) {
        if (match.test(view)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                View found = find(group.getChildAt(index), match);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void screenshot(String name) throws Exception {
        waitForIdleSync();
        SystemClock.sleep(350);
        File directory = new File(getTargetContext().getExternalFilesDir(null), "smoke-screenshots");
        directory.mkdirs();
        Bitmap bitmap = getUiAutomation().takeScreenshot();
        if (bitmap == null) throw new AssertionError("Screenshot unavailable");
        try (FileOutputStream file = new FileOutputStream(new File(directory, name))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, file);
        }
        bitmap.recycle();
    }

    private void serve(ServerSocket fixture) {
        while (!fixture.isClosed()) {
            try (Socket socket = fixture.accept()) {
                socket.setSoTimeout(5000);
                BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                String request = input.readLine();
                if (request == null) continue;
                String line;
                while ((line = input.readLine()) != null && !line.isEmpty()) { /* Consume headers. */ }
                String path = request.split(" ")[1];
                String title = path.equals("/tls") ? "TLS Test" : path.equals("/b") ? "Test B" : path.equals("/renamed") ? "Test Renamed"
                    : path.equals("/a/next") ? "Test A Next" : "Test A";
                String html = "<!doctype html><meta name='viewport' content='width=device-width,initial-scale=1'>"
                    + "<title>" + title + "</title><body style='font-family:sans-serif;padding:24px'>"
                    + "<p>仅用于 APK 自动测试 · 本地示例</p><h1>" + title + "</h1>"
                    + "<p>网页由所选服务器提供。</p><a href='/a/next'>下一页</a></body>";
                if (path.equals("/tls")) {
                    html += "<script src='" + mixedScriptUrl + "'></script><script>"
                        + "fetch('/tls/data').then(r=>r.json()).then(d=>window.tlsFetchLoaded=d.ok)</script>";
                } else if (path.equals("/tls/data")) html = "{\"ok\":true}";
                else if (path.equals("/mixed.js")) html = "window.mixedLoaded=true;";
                byte[] body = html.getBytes(StandardCharsets.UTF_8);
                String status = path.equals("/unavailable") ? "503 Service Unavailable" : "200 OK";
                String contentType = path.equals("/mixed.js") ? "application/javascript"
                    : path.equals("/tls/data") ? "application/json" : "text/html";
                String headers = "HTTP/1.1 " + status + "\r\nContent-Type: " + contentType + "; charset=utf-8\r\n"
                    + "Content-Length: " + body.length + "\r\nConnection: close\r\n\r\n";
                socket.getOutputStream().write(headers.getBytes(StandardCharsets.UTF_8));
                socket.getOutputStream().write(body);
            } catch (Exception ignored) {
                if (fixture.isClosed()) return;
            }
        }
    }
}
