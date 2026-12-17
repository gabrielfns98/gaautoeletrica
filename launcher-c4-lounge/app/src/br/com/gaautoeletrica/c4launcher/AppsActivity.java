package br.com.gaautoeletrica.c4launcher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Lista de todos os apps. Também serve para escolher o app de um atalho
 * (quando aberta com EXTRA_SLOT).
 */
public class AppsActivity extends Activity {
    static final String EXTRA_SLOT = "slot";
    static final String EXTRA_COMPONENT = "component";
    static final String EXTRA_RESET = "reset";

    private static final class Entry {
        ComponentName cn;
        String label;
        Drawable icon;
    }

    private final List<Entry> entries = new ArrayList<>();
    private String slotKey;
    private int accent;
    private float k = 1f;
    private Adapter adapter;
    private TextView status;

    private int px(float dp) { return Ui.dp(this, dp * k); }

    private float sp(float v) { return Ui.t(v) * k; }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Ui.loadFonts(this);
        accent = new Prefs(this).accent();
        slotKey = getIntent().getStringExtra(EXTRA_SLOT);
        float hDp = getResources().getDisplayMetrics().heightPixels / getResources().getDisplayMetrics().density;
        k = Ui.portrait(this) ? Ui.scale(this) : Math.max(0.55f, Math.min(1.25f, hDp / 720f));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundDrawable(new Backdrop(accent));
        root.setPadding(px(36), px(26), px(30), px(16));

        // Cabeçalho
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Slots.Slot slot = slotKey == null ? null : Slots.byKey(slotKey);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView kicker = Ui.text(this, slot == null ? Car.UPPER : "ESCOLHER APP PARA O ATALHO",
                sp(14), Ui.bold(), accent);
        Ui.tracking(kicker, 0.2f);
        titles.addView(kicker);
        TextView title = Ui.text(this, slot == null ? "Todos os apps" : slot.title, sp(34), Ui.medium(), Ui.TEXT);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMargins(0, px(4), 0, 0);
        titles.addView(title, tl);
        status = Ui.text(this, "Carregando…", sp(13), Ui.medium(), Ui.TEXT_FAINT);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-2, -2);
        stl.setMargins(0, px(6), 0, 0);
        titles.addView(status, stl);
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));

        if (slot != null) {
            View reset = headButton(Glyph.RESET, "PADRÃO");
            reset.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent r = new Intent();
                    r.putExtra(EXTRA_SLOT, slotKey);
                    r.putExtra(EXTRA_RESET, true);
                    setResult(RESULT_OK, r);
                    finish();
                }
            });
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, px(64));
            rl.setMargins(0, 0, px(14), 0);
            head.addView(reset, rl);
        }
        View close = headButton(Glyph.CLOSE, "FECHAR");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        head.addView(close, new LinearLayout.LayoutParams(-2, px(64)));
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // Grade
        GridView grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(px(150));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(px(10));
        grid.setHorizontalSpacing(px(10));
        grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        grid.setVerticalScrollBarEnabled(true);
        grid.setClipToPadding(false);
        grid.setPadding(0, px(18), 0, px(18));
        adapter = new Adapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) { choose(entries.get(pos)); }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                openAppInfo(entries.get(pos));
                return true;
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= 19) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    private View headButton(int glyph, String label) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(22), 0, px(24), 0);
        b.setBackgroundDrawable(Ui.panel(this, accent, false));
        b.setClickable(true);
        b.addView(new Glyph(this, glyph, accent), new LinearLayout.LayoutParams(px(24), px(24)));
        TextView t = Ui.text(this, label, sp(16), Ui.bold(), Ui.TEXT);
        Ui.tracking(t, 0.14f);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.setMargins(px(12), 0, 0, 0);
        b.addView(t, l);
        return b;
    }

    private void load() {
        final PackageManager pm = getPackageManager();
        final String own = getPackageName();
        new Thread(new Runnable() {
            @Override public void run() {
                List<ResolveInfo> list = Slots.launchables(pm);
                final List<Entry> out = new ArrayList<>();
                for (ResolveInfo ri : list) {
                    if (ri.activityInfo.packageName.equals(own)) continue;
                    Entry e = new Entry();
                    e.cn = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
                    e.label = String.valueOf(ri.loadLabel(pm));
                    e.icon = ri.loadIcon(pm);
                    out.add(e);
                }
                final Collator col = Collator.getInstance(new Locale("pt", "BR"));
                Collections.sort(out, new Comparator<Entry>() {
                    @Override public int compare(Entry a, Entry b) { return col.compare(a.label, b.label); }
                });
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        entries.clear();
                        entries.addAll(out);
                        adapter.notifyDataSetChanged();
                        status.setText(entries.size() + " apps  ·  "
                                + (slotKey == null ? "toque longo: informações do app" : "toque no app desejado"));
                    }
                });
            }
        }).start();
    }

    private void choose(Entry e) {
        if (slotKey != null) {
            Intent r = new Intent();
            r.putExtra(EXTRA_SLOT, slotKey);
            r.putExtra(EXTRA_COMPONENT, e.cn.flattenToString());
            setResult(RESULT_OK, r);
            finish();
            return;
        }
        try {
            startActivity(Slots.launchIntent(e.cn));
        } catch (ActivityNotFoundException | SecurityException ex) {
            android.widget.Toast.makeText(this, "Não foi possível abrir " + e.label,
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void openAppInfo(Entry e) {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", e.cn.getPackageName(), null)));
        } catch (ActivityNotFoundException ignored) {}
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return entries.size(); }
        @Override public Object getItem(int i) { return entries.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View convert, ViewGroup parent) {
            LinearLayout cell;
            if (convert instanceof LinearLayout) {
                cell = (LinearLayout) convert;
            } else {
                cell = new LinearLayout(AppsActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setPadding(px(10), px(16), px(10), px(14));
                cell.setBackgroundDrawable(Ui.panel(AppsActivity.this, accent, false));
                // Ícone maior (menu Visual): o quadro cresce na mesma medida.
                cell.setLayoutParams(new GridView.LayoutParams(-1, px(150 + Ui.ic(68) - 68)));
                ImageView icon = new ImageView(AppsActivity.this);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cell.addView(icon, new LinearLayout.LayoutParams(px(Ui.ic(68)), px(Ui.ic(68))));
                TextView label = Ui.text(AppsActivity.this, "", sp(15), Ui.medium(), Ui.TEXT);
                label.setGravity(Gravity.CENTER);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, -2);
                ll.setMargins(0, px(12), 0, 0);
                cell.addView(label, ll);
            }
            Entry e = entries.get(i);
            ((ImageView) cell.getChildAt(0)).setImageDrawable(e.icon);
            ((TextView) cell.getChildAt(1)).setText(e.label);
            return cell;
        }
    }
}
