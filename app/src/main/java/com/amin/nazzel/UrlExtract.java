package com.amin.nazzel;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * يستخرج أول رابط من أي نص متلزق: نص المشاركة من تطبيقات زي ساوند كلاود ويوتيوب
 * بيبقى فيه اسم الفنان وهاشتاج وكلام، مش رابط لوحده.
 */
public final class UrlExtract {

    private static final Pattern WITH_SCHEME =
            Pattern.compile("https?://[^\\s<>\"'\\u060C\\u061B]+", Pattern.CASE_INSENSITIVE);

    private static final Pattern BARE_DOMAIN =
            Pattern.compile("(?<![\\w@.-])((?:[a-z0-9][a-z0-9-]*\\.)+(?:com|net|org|me|be|tv|co|io|app|link|gl|to|ly|fm|watch|audio|music|page|site|xyz)(?:/[^\\s<>\"'\\u060C\\u061B]*)?)",
                    Pattern.CASE_INSENSITIVE);

    private static final String TRAILING = ".,;:!?»«)]}\"'”’…،؛-";

    private UrlExtract() {
    }

    /** أول رابط في النص، أو null لو مفيش رابط خالص. */
    public static String first(String text) {
        List<String> all = all(text);
        return all.isEmpty() ? null : all.get(0);
    }

    /** كل الروابط اللي في النص، بالترتيب، من غير تكرار. */
    public static List<String> all(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        String t = text.trim();
        if (t.isEmpty()) return out;

        Matcher m = WITH_SCHEME.matcher(t);
        while (m.find()) {
            String u = clean(m.group());
            if (u.length() > 8 && !out.contains(u)) out.add(u);
        }
        if (!out.isEmpty()) return out;

        Matcher b = BARE_DOMAIN.matcher(t);
        while (b.find()) {
            String u = "https://" + clean(b.group(1));
            if (!out.contains(u)) out.add(u);
        }
        return out;
    }

    private static String clean(String s) {
        String u = s == null ? "" : s.trim();
        int end = u.length();
        while (end > 0 && TRAILING.indexOf(u.charAt(end - 1)) >= 0) end--;
        return u.substring(0, end);
    }
}
