package com.jyc.appcontrol;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** 纯代码布局与通用控件样式。 */
final class Ui {

    static final int BG_PAGE = 0xFFF3F4F6;
    static final int BG_HEADER = 0xFF0F172A;
    static final int TEXT_PRIMARY = 0xFF111827;
    static final int TEXT_SECONDARY = 0xFF64748B;
    static final int ACCENT = 0xFF2563EB;

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable roundBg(int color, float radiusDp, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    static GradientDrawable roundStroke(int color, float radiusDp, int strokeColor,
                                        float strokeDp, Context c) {
        GradientDrawable d = roundBg(color, radiusDp, c);
        d.setStroke(dp(c, strokeDp), strokeColor);
        return d;
    }

    static TextView chip(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(0xFF475569);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        tv.setBackground(roundBg(Color.WHITE, 10, c));
        return tv;
    }

    static void styleChip(TextView tv, boolean selected, Context c) {
        tv.setTextColor(selected ? Color.WHITE : 0xFF475569);
        tv.setBackground(roundBg(selected ? BG_HEADER : Color.WHITE, 10, c));
    }

    static TextView miniButton(Context c, String text, int textColor, int bgColor) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(12);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(textColor);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, 9), dp(c, 5), dp(c, 9), dp(c, 5));
        tv.setBackground(roundBg(bgColor, 8, c));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(c, 4);
        tv.setLayoutParams(lp);
        return tv;
    }

    static TextView badge(Context c, String text, int textColor, int bgColor) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(10);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(textColor);
        tv.setPadding(dp(c, 6), dp(c, 2), dp(c, 6), dp(c, 2));
        tv.setBackground(roundBg(bgColor, 5, c));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(c, 4);
        tv.setLayoutParams(lp);
        return tv;
    }

    static TextView infoBanner(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(11.5f);
        tv.setTextColor(0xFF1E40AF);
        tv.setLineSpacing(dp(c, 2), 1f);
        tv.setPadding(dp(c, 12), dp(c, 9), dp(c, 12), dp(c, 9));
        tv.setBackground(roundStroke(0xFFEFF6FF, 11, 0xFFBFDBFE, 1, c));
        return tv;
    }

    static TextView headerPill(Context c, String text) {
        TextView tv = new TextView(c);
        tv.setText(text);
        tv.setTextSize(11);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, 10), dp(c, 4), dp(c, 10), dp(c, 4));
        return tv;
    }

    static final class SearchBox {
        LinearLayout root;
        EditText edit;
        TextView clear;
    }

    static SearchBox searchBox(Context c, String hint) {
        SearchBox box = new SearchBox();
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.setBackground(roundBg(Color.WHITE, 12, c));
        wrap.setPadding(dp(c, 14), dp(c, 1), dp(c, 5), dp(c, 1));

        EditText edit = new EditText(c);
        edit.setHint(hint);
        edit.setTextSize(14);
        edit.setTextColor(TEXT_PRIMARY);
        edit.setHintTextColor(0xFF94A3B8);
        edit.setSingleLine(true);
        edit.setBackground(null);
        edit.setPadding(0, dp(c, 10), 0, dp(c, 10));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wrap.addView(edit, elp);

        TextView clear = new TextView(c);
        clear.setText("×");
        clear.setTextSize(20);
        clear.setTextColor(0xFF94A3B8);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(dp(c, 9), dp(c, 3), dp(c, 9), dp(c, 5));
        clear.setVisibility(android.view.View.GONE);
        clear.setOnClickListener(v -> edit.setText(""));
        wrap.addView(clear, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        edit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                clear.setVisibility(s != null && s.length() > 0
                        ? android.view.View.VISIBLE : android.view.View.GONE);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        box.root = wrap;
        box.edit = edit;
        box.clear = clear;
        return box;
    }

    static final class ToggleCell {
        LinearLayout root;
        TextView state;
        Switch sw;
    }

    static ToggleCell toggleCell(Context c, String title) {
        ToggleCell cell = new ToggleCell();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setBackground(roundBg(0xFFF8FAFC, 10, c));
        root.setPadding(dp(c, 10), dp(c, 7), dp(c, 5), dp(c, 7));

        LinearLayout textCol = new LinearLayout(c);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        root.addView(textCol, tlp);

        TextView titleView = new TextView(c);
        titleView.setText(title);
        titleView.setTextSize(10.5f);
        titleView.setTextColor(TEXT_SECONDARY);
        textCol.addView(titleView);

        TextView state = new TextView(c);
        state.setTextSize(13);
        state.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        state.setPadding(0, dp(c, 1), 0, 0);
        textCol.addView(state);

        Switch sw = new Switch(c);
        sw.setText("");
        sw.setPadding(0, 0, 0, 0);
        root.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        cell.root = root;
        cell.state = state;
        cell.sw = sw;
        return cell;
    }

    private Ui() {
    }
}