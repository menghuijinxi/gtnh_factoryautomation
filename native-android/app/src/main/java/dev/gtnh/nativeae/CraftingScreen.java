package dev.gtnh.nativeae;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Native task cards and a material workspace that follows the web crafting page. */
final class CraftingScreen {
    final MainActivity app;
    Dialog dialog;
    AlertDialog confirmation;
    LinearLayout materialRows, summary, controls;
    ScrollView materialScroll;
    TextView materialCount, detailNotice;
    Button pauseButton, cancelButton;
    EditText materialSearch;
    JSONObject selectedTask;
    JSONArray materials = new JSONArray();
    String materialFilter = "all", materialQuery = "", appliedMaterialQuery = "", deviceId = "", origin = "";
    int visibleMaterialCount, generation, openedEpoch;
    boolean fetching, pending, materialsLoaded;
    final Runnable detailPoll = () -> refreshDetail(false);
    final Runnable searchChanged = () -> refreshDetail(true);

    CraftingScreen(MainActivity app) { this.app = app; }

    static String statusName(String status) {
        switch (status) {
            case "running": return "运行中";
            case "paused": return "已暂停";
            case "pending": return "正在提交";
            case "completed": return "已完成";
            case "cancelled": return "已取消";
            case "failed": return "提交失败";
            case "unknown": return "状态待确认";
            default: return "状态待确认";
        }
    }

    static boolean ended(JSONObject task) {
        String state = task.optString("status");
        return state.equals("completed") || state.equals("cancelled") || state.equals("failed");
    }

    static BigInteger integer(String value) {
        try { return new BigInteger(value); } catch (Exception invalid) { return BigInteger.ZERO; }
    }

    static String compact(String value) {
        try {
            BigDecimal n = new BigDecimal(value);
            String[] units = {"", "万", "亿", "兆", "京"};
            int unit = 0;
            while (n.abs().compareTo(BigDecimal.valueOf(10000)) >= 0 && unit < units.length - 1) {
                n = n.movePointLeft(4); unit++;
            }
            return n.setScale(unit == 0 ? 0 : 2, RoundingMode.DOWN).stripTrailingZeros().toPlainString() + units[unit];
        } catch (Exception invalid) { return "—"; }
    }

    static double progressPercent(JSONObject task) {
        BigInteger total = integer(task.optString("total"));
        if (total.signum() <= 0) return task.optString("status").equals("completed") ? 100 : 0;
        BigDecimal done = new BigDecimal(total.subtract(integer(task.optString("remaining"))));
        return Math.max(0, Math.min(100, done.multiply(BigDecimal.valueOf(100)).divide(new BigDecimal(total), 4, RoundingMode.DOWN).doubleValue()));
    }

    static String materialState(JSONObject item) {
        if (integer(item.optString("active")).signum() > 0) return "active";
        if (integer(item.optString("pending")).signum() > 0) return "pending";
        return "completed";
    }

    static boolean materialMatches(JSONObject item, String filter) {
        if (filter.equals("pending")) return integer(item.optString("pending")).signum() > 0;
        if (filter.equals("active")) return integer(item.optString("active")).signum() > 0;
        if (filter.equals("completed")) return !item.optBoolean("unfinished", !materialState(item).equals("completed"));
        return true;
    }

    static String duration(String nanos) {
        BigInteger seconds = integer(nanos).divide(BigInteger.valueOf(1000000000L));
        if (seconds.signum() < 0) return "—";
        BigInteger[] minutes = seconds.divideAndRemainder(BigInteger.valueOf(60));
        if (minutes[0].signum() == 0) return seconds + "秒";
        BigInteger[] hours = minutes[0].divideAndRemainder(BigInteger.valueOf(60));
        return hours[0].signum() == 0 ? minutes[0] + "分" + minutes[1] + "秒" : hours[0] + "时" + hours[1] + "分";
    }

    void render(JSONObject data) {
        JSONArray tasks = data.optJSONArray("tasks");
        if (tasks == null) tasks = new JSONArray();
        app.rows = tasks;
        app.total = data.optInt("total", tasks.length());
        LinearLayout heading = app.row();
        TextView count = app.text("合成任务  " + app.total, 16, NativeUi.NAVY);
        count.setTypeface(null, Typeface.BOLD);
        heading.addView(count, new LinearLayout.LayoutParams(0, app.dp(40), 1));
        heading.addView(app.text("未完成优先", 12, NativeUi.GRAY));
        app.body.addView(heading);
        View filters = NativeUi.segmented(app, new String[]{"进行中", "全部"}, new String[]{"active", "all"}, app.craftTaskFilter, value -> {
            app.craftTaskFilter = value; app.offset = 0; app.load();
        });
        LinearLayout.LayoutParams filterLp = new LinearLayout.LayoutParams(-1, app.dp(44));
        filterLp.bottomMargin = app.dp(8);
        app.body.addView(filters, filterLp);
        LinearLayout list = app.scrolling();
        if (tasks.length() == 0) {
            LinearLayout empty = app.card(list);
            TextView title = app.text("暂无匹配的合成任务", 17, NativeUi.NAVY);
            title.setTypeface(null, Typeface.BOLD); empty.addView(title);
            empty.addView(app.label("切换到全部可查看已结束的任务，或修改搜索内容。"));
        }
        boolean terminalHeading = false, activeHeading = false;
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject task = tasks.optJSONObject(i); if (task == null) continue;
            if (ended(task) && !terminalHeading) { list.addView(app.label("已结束")); terminalHeading = true; }
            if (!ended(task) && !activeHeading) { list.addView(app.label("进行中的任务")); activeHeading = true; }
            LinearLayout card = app.card(list);
            card.setTag("craft-task-" + task.optString("id"));
            taskSummary(card, task, false);
            if (!task.optString("matchedMaterial").isEmpty()) card.addView(app.label("命中材料：" + task.optString("matchedMaterial")));
            card.setOnClickListener(v -> open(task));
            card.setContentDescription(productName(task) + "，" + statusName(task.optString("status")) + "，点击查看材料");
        }
        app.pagination();
    }

    String productName(JSONObject task) {
        JSONObject output = task.optJSONObject("output");
        return output == null ? "合成任务" : output.optString("name", "合成任务");
    }

    void taskSummary(LinearLayout parent, JSONObject task, boolean detail) {
        JSONObject output = task.optJSONObject("output");
        LinearLayout top = app.row();
        ImageView icon = new ImageView(app); icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (output != null) app.catalog.bind(icon, output, app.online ? app.api : null);
        else icon.setImageResource(R.drawable.ic_launcher);
        top.addView(icon, new LinearLayout.LayoutParams(app.dp(detail ? 42 : 38), app.dp(detail ? 42 : 38)));
        LinearLayout labels = app.column(); labels.setPadding(app.dp(10), 0, app.dp(6), 0);
        TextView name = app.text(productName(task), detail ? 16 : 15, NativeUi.NAVY);
        name.setTypeface(null, Typeface.BOLD); name.setMaxLines(2); labels.addView(name);
        String quantity = output != null && output.has("count") ? " × " + compact(output.optString("count")) : "";
        name.setText(productName(task) + quantity);
        String cpu = task.optString("cpuName");
        if (cpu.isEmpty()) cpu = task.optString("player", "网页订单");
        labels.addView(app.text(cpu, 12, NativeUi.GRAY));
        top.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(badge(statusName(task.optString("status")), task.optString("status").equals("paused") ? 0xffc77819 : ended(task) ? NativeUi.GRAY : 0xff218b7c));
        parent.addView(top);
        LinearLayout progressMeta = app.row();
        TextView remaining = app.text(task.has("remaining") ? "剩余 " + compact(task.optString("remaining")) + " 项" : "等待进度数据", 12, NativeUi.GRAY);
        progressMeta.addView(remaining, new LinearLayout.LayoutParams(0, app.dp(35), 1));
        TextView percent = app.text(String.format(Locale.ROOT, "%.1f%%", progressPercent(task)), 17, NativeUi.NAVY);
        percent.setTypeface(null, Typeface.BOLD); progressMeta.addView(percent); parent.addView(progressMeta);
        ProgressBar progress = new ProgressBar(app, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(0xffe5e5ea));
        progress.setProgressTintList(ColorStateList.valueOf(0xff269d8b)); progress.setMax(1000); progress.setProgress((int)Math.round(progressPercent(task) * 10));
        progress.setContentDescription("工作进度 " + percent.getText());
        parent.addView(progress, new LinearLayout.LayoutParams(-1, app.dp(5)));
        if (detail && task.has("elapsed")) {
            TextView elapsed = app.text("已用时 " + duration(task.optString("elapsed")), 11, NativeUi.GRAY);
            elapsed.setPadding(0, app.dp(7), 0, 0); parent.addView(elapsed);
        }
        if (task.optString("status").equals("unknown") || !task.optString("error").isEmpty()) {
            String message = task.optString("notice");
            if (message.isEmpty()) message = task.optString("status").equals("unknown") ? "重启前的任务状态待确认，请勿重复下单。" : ApiClient.message(task.optString("error"));
            TextView warning = app.text(message, 12, 0xffb26a19); warning.setPadding(0, app.dp(8), 0, 0); parent.addView(warning);
        }
    }

    TextView badge(String text, int color) {
        TextView badge = app.text(text, 11, color); badge.setPadding(app.dp(7), app.dp(4), app.dp(7), app.dp(4));
        badge.setBackground(NativeUi.surface(app, color == NativeUi.GRAY ? 0xfff2f2f7 : 0xffeaf5f2, 6)); return badge;
    }

    void open(JSONObject task) {
        close(); selectedTask = task; deviceId = app.device; openedEpoch = app.epoch; origin = app.api == null ? "" : app.api.origin;
        materialFilter = "all"; materialQuery = ""; appliedMaterialQuery = "";
        materials = task.optJSONArray("materials"); materialsLoaded = materials != null;
        if (materials == null) materials = new JSONArray();
        LinearLayout content = app.column();
        summary = app.column(); summary.setPadding(0, app.dp(9), 0, app.dp(12)); content.addView(summary);
        updateSummary();
        LinearLayout materialHeading = app.row();
        TextView title = app.text("所需材料", 16, NativeUi.NAVY); title.setTypeface(null, Typeface.BOLD);
        materialHeading.addView(title, new LinearLayout.LayoutParams(0, app.dp(34), 1));
        materialCount = app.text("", 12, NativeUi.GRAY); materialHeading.addView(materialCount); content.addView(materialHeading);
        materialSearch = app.input("搜索材料名称或注册名", false); materialSearch.setTag("craft-material-search");
        materialSearch.setTextSize(13); materialSearch.setPadding(app.dp(12), 0, app.dp(12), 0);
        materialSearch.setBackground(NativeUi.surface(app, NativeUi.PALE, 10));
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(-1, app.dp(44)); searchLp.bottomMargin = app.dp(6); content.addView(materialSearch, searchLp);
        View materialFilters = NativeUi.segmented(app, new String[]{"全部", "待加工", "正在加工", "已完成"}, new String[]{"all", "pending", "active", "completed"}, materialFilter, value -> {
            materialFilter = value; renderMaterials();
        });
        materialFilters.setTag("craft-material-filters"); content.addView(materialFilters, new LinearLayout.LayoutParams(-1, app.dp(44)));
        materialScroll = new ScrollView(app); materialScroll.setTag("craft-material-scroll"); materialScroll.setFillViewport(false);
        materialRows = app.column(); materialScroll.addView(materialRows);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, 0, 1); scrollLp.topMargin = app.dp(10); content.addView(materialScroll, scrollLp);
        controls = app.column(); controls.setTag("craft-fixed-controls"); controls.setPadding(0, app.dp(9), 0, 0);
        View divider = new View(app); divider.setBackgroundColor(0xffe5e5ea); controls.addView(divider, new LinearLayout.LayoutParams(-1, app.dp(1)));
        detailNotice = app.text("", 11, NativeUi.GRAY); detailNotice.setPadding(0, app.dp(5), 0, app.dp(6)); detailNotice.setMaxLines(2); controls.addView(detailNotice);
        LinearLayout actions = app.row();
        pauseButton = app.button("暂停任务", () -> confirmControl(false), true); pauseButton.setTag("craft-pause");
        cancelButton = app.button("取消任务", () -> confirmControl(true), false); cancelButton.setTag("craft-cancel");
        cancelButton.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}}, new int[]{0xffaeaeb2, 0xffff3b30}));
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, app.dp(44), 1); left.rightMargin = app.dp(8); actions.addView(pauseButton, left); actions.addView(cancelButton, new LinearLayout.LayoutParams(0, app.dp(44), 1));
        controls.addView(actions); content.addView(controls); updateControls(); renderMaterials();
        dialog = NativeUi.sheet(app, "合成进度", content, Math.min(app.getResources().getDisplayMetrics().heightPixels - app.dp(42), app.dp(870)));
        final int opened = generation;
        dialog.setOnDismissListener(d -> { if (opened == generation) clearDetail(); });
        materialSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                materialQuery = text.toString().trim(); renderMaterials(); app.ui.removeCallbacks(searchChanged);
                if (app.online) app.ui.postDelayed(searchChanged, 400);
            }
            public void afterTextChanged(Editable text) {}
        });
        if (app.online) refreshDetail(false);
    }

    void updateSummary() { if (summary != null && selectedTask != null) { summary.removeAllViews(); taskSummary(summary, selectedTask, true); } }

    boolean valid() {
        return dialog != null && dialog.isShowing() && !app.isFinishing() && !app.isDestroyed() && app.craftingUi == this && app.page.equals("crafting") && deviceId.equals(app.device) && (app.api == null ? origin.isEmpty() : origin.equals(app.api.origin));
    }

    void updateControls() {
        if (pauseButton == null) return;
        boolean allowed = selectedTask != null && selectedTask.optBoolean("canControl") && !ended(selectedTask) && !selectedTask.optString("craftingId").isEmpty();
        pauseButton.setEnabled(allowed && !pending); cancelButton.setEnabled(allowed && !pending);
        pauseButton.setText(pending ? "正在处理…" : selectedTask != null && selectedTask.optString("status").equals("paused") ? "继续任务" : "暂停任务");
        detailNotice.setText(pending ? "正在处理，请勿重复操作" : allowed ? "任务操作会影响 ME 网络中的当前合成" : ended(selectedTask) ? "任务已结束，无法继续操作" : "当前任务不可控制，材料仅供查看");
    }

    void renderMaterials() {
        if (materialRows == null) return;
        materialRows.removeAllViews(); visibleMaterialCount = 0;
        ArrayList<JSONObject> shown = new ArrayList<>();
        String q = materialQuery.toLowerCase(Locale.ROOT);
        for (int i = 0; i < materials.length(); i++) {
            JSONObject item = materials.optJSONObject(i); if (item == null || !materialMatches(item, materialFilter)) continue;
            if (!q.isEmpty() && !(app.online && appliedMaterialQuery.equals(materialQuery)) && !searchText(item).contains(q)) continue; shown.add(item);
        }
        shown.sort((a, b) -> Boolean.compare(materialState(a).equals("completed"), materialState(b).equals("completed")));
        visibleMaterialCount = shown.size();
        materialCount.setText(shown.size() + " / " + materials.length() + " 种");
        for (JSONObject item : shown) materialCard(item);
        if (shown.isEmpty()) materialRows.addView(app.label(!materialsLoaded ? "正在读取材料…" : !q.isEmpty() || !materialFilter.equals("all") ? "没有匹配的材料，请修改搜索或筛选。" : "暂无可读取的材料列表"));
        if (materials.length() >= 512) materialRows.addView(app.label("服务端最多返回 512 种材料，当前列表可能未完整。输入名称可在服务端进一步查找。"));
    }

    String searchText(JSONObject item) {
        return (item.optString("name") + " " + item.optString("registry") + " " + item.optString("mod") + " " + item.optString("description")).toLowerCase(Locale.ROOT);
    }

    void materialCard(JSONObject item) {
        String state = materialState(item);
        int color = state.equals("active") ? NativeUi.BLUE : state.equals("pending") ? 0xffb97b23 : 0xff219477;
        LinearLayout card = app.column(); card.setTag("craft-material-" + item.optString("key")); card.setPadding(app.dp(12), app.dp(11), app.dp(12), app.dp(6));
        GradientDrawable background = NativeUi.surface(app, state.equals("active") ? 0xfff0f6ff : 0xfff7f8fa, 12); background.setStroke(app.dp(1), state.equals("active") ? 0xffc2d9ff : 0xffe8ebef); card.setBackground(background);
        LinearLayout heading = app.row(); ImageView icon = new ImageView(app); icon.setScaleType(ImageView.ScaleType.FIT_CENTER); app.catalog.bind(icon, item, app.online ? app.api : null); heading.addView(icon, new LinearLayout.LayoutParams(app.dp(35), app.dp(35)));
        LinearLayout title = app.column(); title.setPadding(app.dp(10), 0, 0, 0); TextView name = app.text(item.optString("name", "未知材料"), 14, NativeUi.NAVY); name.setMaxLines(2); name.setTypeface(null, Typeface.BOLD); title.addView(name);
        TextView status = app.text(state.equals("active") ? "● 正在加工" : state.equals("pending") ? "◷ 待加工" : "✓ 已完成", 11, color); title.addView(status); heading.addView(title, new LinearLayout.LayoutParams(0, -2, 1)); card.addView(heading);
        LinearLayout counts = app.row(); counts.setPadding(0, app.dp(10), 0, app.dp(5));
        materialMetric(counts, item, "stored", "库存", NativeUi.NAVY); materialMetric(counts, item, "pending", "待加工", NativeUi.NAVY); materialMetric(counts, item, "active", "正在加工", NativeUi.BLUE); card.addView(counts);
        LinearLayout footer = app.row(); TextView info = app.text(item.optBoolean("fluid") ? "流体 · mB" : "", 10, NativeUi.GRAY); footer.addView(info, new LinearLayout.LayoutParams(0, app.dp(44), 1));
        Button chain = app.button("查看链 →", () -> {
            if (!valid() || !app.online) { app.toast("连接 AE 网络后可查看本次任务合成链"); return; }
            app.chain(item, selectedTask.optString("id"));
        }, false); chain.setTextSize(12); chain.setBackgroundColor(Color.TRANSPARENT); footer.addView(chain, new LinearLayout.LayoutParams(app.dp(105), app.dp(44))); card.addView(footer);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2); cardLp.bottomMargin = app.dp(10); materialRows.addView(card, cardLp);
    }

    void materialMetric(LinearLayout parent, JSONObject item, String key, String title, int color) {
        LinearLayout metric = app.column(); metric.addView(app.text(title, 11, NativeUi.GRAY));
        TextView value = app.text(compact(item.optString(key, "0")), 15, color); value.setTypeface(null, Typeface.BOLD); value.setContentDescription(title + " " + item.optString(key, "0")); metric.addView(value);
        parent.addView(metric, new LinearLayout.LayoutParams(0, app.dp(39), 1));
    }

    void refreshDetail(boolean search) {
        app.ui.removeCallbacks(detailPoll);
        if (!valid() || !app.online || pending || !DeviceRouting.isAe(app.currentDevice())) return;
        if (fetching) { if (search) app.ui.postDelayed(searchChanged, 400); return; }
        fetching = true;
        int request = generation;
        String id = selectedTask.optString("id"), expectedCrafting = selectedTask.optString("craftingId"), network = deviceId, q = materialQuery;
        ApiClient client = app.api;
        app.work(() -> {
            int offset = 0;
            while (offset <= 10000) {
                JSONObject result = client.get("devices/" + network + "/views/tasks" + ApiClient.query("selected", id, "q", "", "materialQ", q, "taskFilter", "all", "materialFilter", "all", "offset", offset, "limit", 200));
                JSONArray tasks = result.optJSONArray("tasks");
                if (tasks == null || tasks.length() == 0) return new JSONObject();
                for (int i = 0; i < tasks.length(); i++) { JSONObject task = tasks.optJSONObject(i); if (task != null && task.optString("id").equals(id)) { app.catalog.enrich(task, client); return task; } }
                offset += tasks.length(); if (offset >= result.optInt("total", offset)) break;
            }
            return new JSONObject();
        }, task -> {
            if (request != generation || !valid()) return; fetching = false;
            if (task.optString("id").isEmpty()) { selectedTask.put("canControl", false); detailNotice.setText("任务已不可读取，请关闭并刷新任务列表"); pauseButton.setEnabled(false); cancelButton.setEnabled(false); return; }
            if (!expectedCrafting.isEmpty() && !task.optString("craftingId").isEmpty() && !expectedCrafting.equals(task.optString("craftingId"))) { selectedTask.put("canControl", false); updateControls(); detailNotice.setText("CPU 上的任务已变更，请关闭并重新选择"); return; }
            if (!q.equals(materialQuery)) { refreshDetail(true); return; }
            selectedTask = task; JSONArray next = task.optJSONArray("materials"); materialsLoaded = true; appliedMaterialQuery = q;
            materials = next == null ? new JSONArray() : next;
            int scrollY = materialScroll.getScrollY(); updateSummary(); updateControls(); renderMaterials(); materialScroll.post(() -> { if (request == generation && valid()) materialScroll.scrollTo(0, scrollY); });
            if (!ended(task)) app.ui.postDelayed(detailPoll, 6000);
        }, error -> {
            if (request != generation || !valid()) return; fetching = false;
            detailNotice.setText("材料更新失败，可关闭后重新打开");
            if (error instanceof ApiClient.ApiError && ((ApiClient.ApiError)error).status == 401) { close(); app.online = false; app.login(); }
        });
    }

    void confirmControl(boolean cancel) {
        if (!valid() || pending || !selectedTask.optBoolean("canControl") || ended(selectedTask) || selectedTask.optString("craftingId").isEmpty()) return;
        if (!app.online) { app.toast("当前处于离线模式，无法操作任务"); return; }
        NativeUi.hideKeyboard(app); pending = true; updateControls(); app.ui.removeCallbacks(detailPoll);
        final String task = selectedTask.optString("id"), crafting = selectedTask.optString("craftingId");
        final int request = generation;
        boolean paused = selectedTask.optString("status").equals("paused");
        confirmation = new NativeUi.AlertBuilder(app).setTitle(cancel ? "取消这个合成任务？" : paused ? "继续合成任务？" : "暂停合成任务？")
            .setMessage(cancel ? "将取消「" + productName(selectedTask) + "」的当前合成。已完成的加工不会撤销。" : "将" + (paused ? "继续" : "暂停") + "「" + productName(selectedTask) + "」的当前合成。")
            .setNegativeButton("返回", (d, w) -> unlock())
            .setPositiveButton(cancel ? "取消任务" : "确认", (d, w) -> sendControl(cancel, task, crafting, request)).create();
        confirmation.setOnCancelListener(d -> unlock()); confirmation.show(); NativeUi.styleDialog(confirmation);
        if (cancel) confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(0xffff3b30);
    }

    void sendControl(boolean cancel, String task, String crafting, int request) {
        if (!valid() || request != generation || !app.online || !DeviceRouting.isAe(app.currentDevice())) { unlock(); app.toast("网络或任务已切换，请重新打开任务"); return; }
        String network = deviceId; ApiClient client = app.api;
        app.work(() -> client.post("devices/" + network + "/actions/" + (cancel ? "cancel" : "pause"), new JSONObject().put("id", task).put("craftingId", crafting)), result -> {
            if (request != generation || !valid()) return;
            pending = false; selectedTask.put("status", result.optString("status", selectedTask.optString("status")));
            if (cancel) selectedTask.put("canControl", false);
            updateSummary(); updateControls(); app.toast(cancel ? "任务已取消" : statusName(selectedTask.optString("status")));
            app.load(); if (!cancel) refreshDetail(false);
        }, error -> {
            if (request != generation || !valid()) return;
            unlock(); app.toast(error.getMessage());
            if (error instanceof ApiClient.ApiError && ((ApiClient.ApiError)error).status == 409) { try { selectedTask.put("canControl", false); } catch (org.json.JSONException ignored) {} updateControls(); detailNotice.setText("任务已变更，请关闭并重新选择"); }
        });
    }

    void unlock() { pending = false; if (valid()) { updateControls(); if (app.online) refreshDetail(false); } }

    void clearDetail() {
        generation++; fetching = false; pending = false;
        app.ui.removeCallbacks(detailPoll); app.ui.removeCallbacks(searchChanged);
        if (confirmation != null && confirmation.isShowing()) confirmation.dismiss(); confirmation = null;
    }

    void close() {
        clearDetail();
        Dialog previous = dialog; dialog = null;
        if (previous != null && previous.isShowing()) previous.dismiss();
    }
}
