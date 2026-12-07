package dev.gtnh.nativeae;

import android.graphics.Paint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.AbsListView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;

/** Equal-height grid cell, including when craftability or text length differs. */
final class CatalogTile extends LinearLayout {
    private final MainActivity app;
    private final ImageView icon;
    private final TextView name, quantity, status;

    CatalogTile(MainActivity app) {
        super(app);
        this.app = app;
        setOrientation(VERTICAL);
        setPadding(app.dp(12), app.dp(14), app.dp(12), app.dp(12));
        setBackground(app.shape(android.graphics.Color.WHITE, 14));

        icon = new ImageView(app);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        addView(icon, new LayoutParams(-1, app.dp(50)));

        name = app.text("", 14, MainActivity.INK);
        name.setTag("catalog-name");
        name.setLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.TOP | Gravity.START);
        name.setPadding(0, app.dp(8), 0, 0);
        int nameHeight = textHeight(name, 2) + app.dp(8);
        addView(name, new LayoutParams(-1, nameHeight));

        quantity = app.text("", 12, MainActivity.TEAL);
        quantity.setTag("catalog-quantity");
        quantity.setSingleLine(true);
        quantity.setEllipsize(TextUtils.TruncateAt.END);
        int quantityHeight = textHeight(quantity, 1);
        addView(quantity, new LayoutParams(-1, quantityHeight));

        status = app.text("可合成", 11, MainActivity.TEAL);
        status.setTag("catalog-status");
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        int statusHeight = textHeight(status, 1);
        addView(status, new LayoutParams(-1, statusHeight));

        // GridView advances each row using its cell geometry. Reserve the same
        // text lines for every item and grow with the actual scaled font metrics.
        int height = getPaddingTop() + app.dp(50) + nameHeight + quantityHeight
            + statusHeight + getPaddingBottom();
        setLayoutParams(new AbsListView.LayoutParams(-1, height));
    }

    private static int textHeight(TextView view, int lines) {
        Paint.FontMetricsInt metrics = view.getPaint().getFontMetricsInt();
        int fontPadding = view.getIncludeFontPadding()
            ? Math.max(0, metrics.ascent - metrics.top) + Math.max(0, metrics.bottom - metrics.descent)
            : 0;
        return view.getLineHeight() * lines + fontPadding;
    }

    void bind(JSONObject item, int position) {
        setTag("catalog-tile-" + position);
        app.catalog.bind(icon, item, app.online ? app.api : null);
        String title = item.optString("name", "未知物品");
        name.setText(title);
        name.setContentDescription(title);
        String count = item.has("count")
            ? MainActivity.amount(item.optString("count")) + (item.optBoolean("fluid") ? " mB" : "")
            : item.optString("groupName");
        quantity.setText(count);
        quantity.setContentDescription(count);
        // Invisible keeps the row's height; a missing status must never shorten
        // one column and move the next grid row into its neighbour.
        status.setVisibility(item.optBoolean("craftable") ? View.VISIBLE : View.INVISIBLE);
        setOnClickListener(view -> app.itemDetail(item));
    }
}
