package id.lega.storage;

import android.content.Context;

import java.util.Locale;

final class Lang {
    private Lang() { }

    static String code(Context context) {
        String saved = context.getSharedPreferences("local", Context.MODE_PRIVATE).getString("lang", "");
        if ("id".equals(saved) || "en".equals(saved)) return saved;
        // Android still reports Indonesian as the legacy "in" code on many devices.
        String system = Locale.getDefault().getLanguage();
        return "in".equals(system) || "id".equals(system) ? "id" : "en";
    }

    static String t(Context context, String id, String en) {
        return "en".equals(code(context)) ? en : id;
    }

    static String countLabel(Context context, int count, String idWord, String enSingular, String enPlural) {
        return count + " " + ("en".equals(code(context)) ? (count == 1 ? enSingular : enPlural) : idWord);
    }
}
