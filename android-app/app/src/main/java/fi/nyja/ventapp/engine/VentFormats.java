package fi.nyja.ventapp.engine;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A user example is a hint. Never treat user input as a regular expression. */
public final class VentFormats {
    private static final Pattern LABEL = Pattern.compile(
            "^([\\p{L}][\\p{L}_.]*+)([^\\d]*?)(\\d{2,4})([^\\d]*?)"
            + "(?:\\s*([+-]\\s*\\d{1,4}(?:[.,]\\d+)?(?:\\s*(?:L/S|M³/H|M3/H))?))?$");
    private static volatile Derived preferred;

    public static final class Derived {
        final String name;
        final String prefix;
        final String suffix;
        final boolean nameOnly;

        Derived(Matcher m, boolean nameOnly) {
            name = m.group(1).replaceFirst("[-.]+$", "");
            prefix = m.group(1) + m.group(2);
            suffix = m.group(4).trim();
            this.nameOnly = nameOnly;
        }

        boolean matches(Matcher m) {
            if (nameOnly) return name.equals(m.group(1));
            return prefix.equals(m.group(1) + m.group(2)) && suffix.equals(m.group(4).trim());
        }
    }

    private VentFormats() {}

    public static void use(String example) {
        preferred = derive(example);
    }

    public static boolean active() {
        return preferred != null;
    }

    public static Derived derive(String example) {
        if (example == null || example.length() > 256) return null;
        String text = LabelParser.normalize(example);
        boolean nameOnly = text.matches("[\\p{L}]{2,40}");
        Matcher m = LABEL.matcher(nameOnly ? text + " 125" : text);
        return m.matches() ? new Derived(m, nameOnly) : null;
    }

    static boolean matches(String raw) {
        Derived hint = preferred;
        if (hint == null || raw == null || raw.length() > 256) return false;
        Matcher m = LABEL.matcher(LabelParser.normalize(raw));
        return m.matches() && hint.matches(m);
    }

    static Vent parse(String raw, double x, double y, double confidence) {
        Derived hint = preferred;
        if (hint == null || raw.length() > 256) return null;
        Matcher m = LABEL.matcher(LabelParser.normalize(raw));
        if (!m.matches() || !hint.matches(m)) return null;
        LabelParser.Airflow flow = LabelParser.parseAirflowToken(m.group(5));
        String catalogKind = LabelParser.current().classify(hint.name, null, false);
        String kind = catalogKind;
        if (flow != null && flow.signed) kind = flow.value < 0 ? "exhaust" : "supply";
        // An unknown product needs a signed flow, possibly on the next line.
        String name = catalogKind != null
                ? LabelParser.current().storeName(hint.name) : hint.name.toLowerCase(Locale.ROOT);
        return new Vent(name, kind, m.group(3), flow == null ? null : Math.abs(flow.value),
                1, x, y, raw, confidence);
    }
}
