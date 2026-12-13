package br.com.gaautoeletrica.c4launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

/** Preferências: app escolhido para cada atalho e cor de destaque. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("c4launcher", Context.MODE_PRIVATE);
    }

    ComponentName slot(String key) {
        String v = p.getString("slot_" + key, null);
        return v == null ? null : ComponentName.unflattenFromString(v);
    }

    void setSlot(String key, ComponentName cn) {
        if (cn == null) p.edit().remove("slot_" + key).apply();
        else p.edit().putString("slot_" + key, cn.flattenToString()).apply();
    }

    int accentIndex() {
        int i = p.getInt("accent", 0);
        return (i < 0 || i >= Ui.ACCENTS.length) ? 0 : i;
    }

    void setAccentIndex(int i) { p.edit().putInt("accent", i).apply(); }

    int accent() { return Ui.ACCENTS[accentIndex()]; }

    boolean askedLocation() { return p.getBoolean("asked_location", false); }

    void setAskedLocation() { p.edit().putBoolean("asked_location", true).apply(); }
}
