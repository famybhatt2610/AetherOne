package com.aether.one;

import org.json.JSONObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jarvis's built-in skills that need no AI: calculator, unit conversion,
 * currency conversion (free ECB rates via Frankfurter, no key) and world time.
 * Each method returns a spoken answer, or null if the sentence isn't for it.
 */
final class Smart {

    // ================================================================== calculator

    static String calc(String raw) {
        String t = " " + raw.toLowerCase(Locale.ROOT).trim() + " ";
        t = t.replaceAll("(what is|what's|whats|calculate|compute|how much is|solve|kitna hai|kitne hote hain|kitna hota hai|batao|equals|=|\\?)", " ");
        t = t.replaceAll("(\\d),(\\d{3})", "$1$2").replaceAll("(\\d),(\\d{3})", "$1$2");
        t = t.replaceAll("(\\d+(?:\\.\\d+)?)\\s*(%|percent|pratishat)\\s*(of|ka|ki|ke)\\s", "($1/100)* ");
        t = t.replaceAll("square root of|sqrt of|root of|√", " sqrt ");
        t = t.replaceAll("to the power of|raised to|power", " ^ ");
        t = t.replaceAll("\\bsquared\\b", " ^2 ").replaceAll("\\bcubed\\b", " ^3 ");
        t = t.replaceAll("multiplied by|\\btimes\\b|\\binto\\b|\\bguna\\b|×|(?<=\\d)\\s*x\\s*(?=\\d)", " * ");
        t = t.replaceAll("divided by|\\bover\\b|\\bbhag\\b|÷", " / ");
        t = t.replaceAll("\\bplus\\b|\\bjod\\b|\\badd\\b", " + ");
        t = t.replaceAll("\\bminus\\b|\\bghata\\b|\\bsubtract\\b", " - ");
        t = t.trim();
        if (!t.matches("[0-9+\\-*/^().\\s]*(sqrt[0-9+\\-*/^().\\s]*)*") || !t.matches(".*\\d.*")) return null;
        if (!t.matches(".*[+\\-*/^].*") && !t.contains("sqrt")) return null;
        if (t.matches("^-?\\d+(\\.\\d+)?$")) return null;
        try {
            Parser p = new Parser(t.replace(" ", ""));
            double v = p.expr();
            if (p.pos != p.s.length()) return null;
            if (Double.isNaN(v) || Double.isInfinite(v)) return "That's undefined — for example, you can't divide by zero.";
            return "That's " + fmt(v) + ".";
        } catch (Exception e) {
            return null;
        }
    }

    static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9 && Math.abs(v) < 1e15) return NumberFormat.getInstance(Locale.US).format((long) Math.rint(v));
        BigDecimal b = new BigDecimal(v).setScale(Math.abs(v) >= 1 ? 4 : 8, RoundingMode.HALF_UP).stripTrailingZeros();
        String s = b.toPlainString();
        int dot = s.indexOf('.');
        String whole = dot < 0 ? s : s.substring(0, dot);
        try { whole = NumberFormat.getInstance(Locale.US).format(Long.parseLong(whole)); } catch (Exception ignored) { }
        return dot < 0 ? whole : whole + s.substring(dot);
    }

    private static final class Parser {
        final String s;
        int pos;

        Parser(String s) { this.s = s; }

        double expr() {
            double v = term();
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == '+') { pos++; v += term(); }
                else if (c == '-') { pos++; v -= term(); }
                else break;
            }
            return v;
        }

        double term() {
            double v = factor();
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == '*') { pos++; v *= factor(); }
                else if (c == '/') { pos++; v /= factor(); }
                else if (c == '(' || s.startsWith("sqrt", pos)) v *= factor();   // implicit multiply: 2(3+4)
                else break;
            }
            return v;
        }

        double factor() {
            double v = unary();
            if (pos < s.length() && s.charAt(pos) == '^') { pos++; v = Math.pow(v, factor()); }
            return v;
        }

        double unary() {
            if (pos < s.length() && s.charAt(pos) == '-') { pos++; return -unary(); }
            if (pos < s.length() && s.charAt(pos) == '+') { pos++; return unary(); }
            return primary();
        }

        double primary() {
            if (s.startsWith("sqrt", pos)) { pos += 4; return Math.sqrt(factor()); }
            if (pos < s.length() && s.charAt(pos) == '(') {
                pos++;
                double v = expr();
                if (pos >= s.length() || s.charAt(pos) != ')') throw new IllegalArgumentException();
                pos++;
                return v;
            }
            int start = pos;
            while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) pos++;
            if (start == pos) throw new IllegalArgumentException();
            return Double.parseDouble(s.substring(start, pos));
        }
    }

    // ================================================================== units

    private static final Map<String, double[]> UNITS = new HashMap<>();   // name -> {dimension, factor to base}
    private static final Map<String, String> UNIT_NAMES = new HashMap<>();

    private static void u(int dim, double f, String display, String... names) {
        for (String n : names) { UNITS.put(n, new double[]{dim, f}); UNIT_NAMES.put(n, display); }
    }

    static {
        u(1, 1, "metres", "m", "meter", "meters", "metre", "metres");
        u(1, 1000, "kilometres", "km", "kms", "kilometer", "kilometers", "kilometre", "kilometres");
        u(1, 0.01, "centimetres", "cm", "centimeter", "centimeters", "centimetre", "centimetres");
        u(1, 0.001, "millimetres", "mm", "millimeter", "millimeters");
        u(1, 1609.344, "miles", "mi", "mile", "miles");
        u(1, 0.9144, "yards", "yd", "yard", "yards");
        u(1, 0.3048, "feet", "ft", "foot", "feet");
        u(1, 0.0254, "inches", "inch", "inches");
        u(2, 1, "kilograms", "kg", "kgs", "kilo", "kilos", "kilogram", "kilograms");
        u(2, 0.001, "grams", "g", "gm", "gram", "grams");
        u(2, 1e-6, "milligrams", "mg", "milligram", "milligrams");
        u(2, 0.45359237, "pounds", "lb", "lbs", "pound", "pounds");
        u(2, 0.0283495, "ounces", "oz", "ounce", "ounces");
        u(2, 1000, "tonnes", "ton", "tons", "tonne", "tonnes");
        u(2, 100, "quintals", "quintal", "quintals");
        u(3, 1, "litres", "l", "liter", "liters", "litre", "litres");
        u(3, 0.001, "millilitres", "ml", "milliliter", "milliliters", "millilitre", "millilitres");
        u(3, 3.78541, "US gallons", "gal", "gallon", "gallons");
        u(3, 0.24, "cups", "cup", "cups");
        u(4, 1, "km/h", "kmh", "kmph", "km/h", "kilometers per hour", "kilometres per hour");
        u(4, 1.609344, "mph", "mph", "miles per hour");
        u(4, 3.6, "metres per second", "m/s", "mps", "meters per second");
        u(4, 1.852, "knots", "knot", "knots");
        u(5, 1, "square metres", "sq m", "sqm", "square meter", "square meters", "square metre", "square metres");
        u(5, 0.09290304, "square feet", "sq ft", "sqft", "square foot", "square feet");
        u(5, 4046.8564224, "acres", "acre", "acres");
        u(5, 10000, "hectares", "hectare", "hectares", "ha");
        u(5, 1e6, "square kilometres", "sq km", "square kilometer", "square kilometers");
        u(6, 1, "bytes", "byte", "bytes");
        u(6, 1024, "KB", "kb", "kilobyte", "kilobytes");
        u(6, 1048576, "MB", "mb", "megabyte", "megabytes");
        u(6, 1073741824, "GB", "gb", "gigabyte", "gigabytes");
        u(6, 1099511627776.0, "TB", "tb", "terabyte", "terabytes");
    }

    private static final Pattern CONV = Pattern.compile(
            "^(?:convert |how many |what is |what's )?(-?\\d+(?:\\.\\d+)?) ?([a-z°/ ]+?) (?:to|in|into|=|equals|me|mein) ([a-z°/ ]+?)\\??$");

    static String units(String raw) {
        Matcher m = CONV.matcher(raw.toLowerCase(Locale.ROOT).replace(",", "").trim());
        if (!m.find()) return null;
        double v = Double.parseDouble(m.group(1));
        String a = m.group(2).trim(), b = m.group(3).trim();
        String ta = temp(a), tb = temp(b);
        if (ta != null && tb != null) {
            double c = ta.equals("c") ? v : ta.equals("f") ? (v - 32) * 5 / 9 : v - 273.15;
            double out = tb.equals("c") ? c : tb.equals("f") ? c * 9 / 5 + 32 : c + 273.15;
            return fmt(v) + tempName(ta) + " is " + fmt(Math.round(out * 10) / 10.0) + tempName(tb) + ".";
        }
        double[] ua = UNITS.get(a), ub = UNITS.get(b);
        if (ua == null || ub == null || ua[0] != ub[0]) return null;
        double out = v * ua[1] / ub[1];
        return fmt(v) + " " + unitName(a, v) + " is " + fmt(out) + " " + unitName(b, out) + ".";
    }

    private static String unitName(String key, double v) {
        String n = UNIT_NAMES.get(key);
        if (Math.abs(v - 1) > 1e-9) return n;
        if (n.equals("feet")) return "foot";
        if (n.equals("inches")) return "inch";
        if (n.endsWith("s") && !n.endsWith("ss") && !n.contains("per") && !n.contains("/")) return n.substring(0, n.length() - 1);
        return n;
    }

    private static String temp(String s) {
        s = s.replace("degrees ", "").replace("degree ", "").replace("°", "").trim();
        if (s.equals("c") || s.equals("celsius") || s.equals("centigrade")) return "c";
        if (s.equals("f") || s.equals("fahrenheit")) return "f";
        if (s.equals("k") || s.equals("kelvin")) return "k";
        return null;
    }

    private static String tempName(String t) { return t.equals("c") ? " degrees Celsius" : t.equals("f") ? " degrees Fahrenheit" : " kelvin"; }

    // ================================================================== currency

    private static final Map<String, String> CUR = new HashMap<>();
    private static final Map<String, String> CUR_NAME = new HashMap<>();

    private static void cur(String code, String name, String... words) {
        CUR.put(code.toLowerCase(Locale.ROOT), code);
        CUR_NAME.put(code, name);
        for (String w : words) CUR.put(w, code);
    }

    static {
        cur("USD", "US dollars", "dollar", "dollars", "$", "us dollar", "us dollars", "usd");
        cur("INR", "Indian rupees", "rupee", "rupees", "rs", "₹", "inr", "rupaye", "rupay", "indian rupees");
        cur("EUR", "euros", "euro", "euros", "€");
        cur("GBP", "British pounds", "pound sterling", "british pound", "british pounds", "£", "sterling");
        cur("AED", "UAE dirhams", "dirham", "dirhams");
        cur("SAR", "Saudi riyals", "riyal", "riyals", "saudi riyal");
        cur("JPY", "Japanese yen", "yen");
        cur("CNY", "Chinese yuan", "yuan", "rmb");
        cur("SGD", "Singapore dollars", "singapore dollar", "singapore dollars");
        cur("AUD", "Australian dollars", "australian dollar", "australian dollars");
        cur("CAD", "Canadian dollars", "canadian dollar", "canadian dollars");
        cur("CHF", "Swiss francs", "swiss franc", "swiss francs", "franc", "francs");
        cur("HKD", "Hong Kong dollars", "hong kong dollar", "hong kong dollars");
        cur("THB", "Thai baht", "baht");
        cur("MYR", "Malaysian ringgit", "ringgit");
        cur("KRW", "South Korean won", "won");
        cur("NZD", "New Zealand dollars", "new zealand dollar");
        cur("ZAR", "South African rand", "rand");
        cur("BRL", "Brazilian real", "real", "reais");
        cur("TRY", "Turkish lira", "lira");
        cur("SEK", "Swedish krona", "krona");
        cur("IDR", "Indonesian rupiah", "rupiah");
        cur("PHP", "Philippine pesos", "philippine peso");
        cur("MXN", "Mexican pesos", "peso", "pesos", "mexican peso");
    }

    // Currencies pegged to the US dollar (not in the ECB list): rate = units per 1 USD
    private static final Map<String, Double> PEG = new HashMap<>();

    static {
        PEG.put("AED", 3.6725);
        PEG.put("SAR", 3.75);
    }

    private static final Pattern CURRENCY = Pattern.compile(
            "^(?:convert |what is |what's |how much is )?([$₹€£]?)\\s?(\\d+(?:\\.\\d+)?)\\s?([a-z$₹€£ ]*?) (?:to|in|into|me|mein) ([a-z$₹€£ ]+?)\\??$");

    /** Blocks on the network: call from a background thread. */
    static String currency(String raw) {
        Matcher m = CURRENCY.matcher(raw.toLowerCase(Locale.ROOT).replace(",", "").trim());
        if (!m.find()) return null;
        String fromWord = (m.group(1) + " " + m.group(3)).trim(), toWord = m.group(4).trim();
        String from = CUR.get(fromWord), to = CUR.get(toWord);
        if (from == null && !m.group(1).isEmpty()) from = CUR.get(m.group(1));
        if (from == null || to == null || from.equals(to)) return null;
        double amount = Double.parseDouble(m.group(2));
        try {
            double rate = rate(from, to);
            return fmt(amount) + " " + CUR_NAME.get(from) + " is about " + fmt(Math.round(amount * rate * 100) / 100.0) + " " + CUR_NAME.get(to)
                    + ". (Today's reference rate: 1 " + from + " = " + fmt(rate) + " " + to + ".)";
        } catch (Exception e) {
            return "I couldn't get today's exchange rate. Please check the internet connection.";
        }
    }

    private static double rate(String from, String to) throws Exception {
        // convert pegged currencies through USD
        if (PEG.containsKey(from)) return rate("USD", to) / PEG.get(from);
        if (PEG.containsKey(to)) return rate(from, "USD") * PEG.get(to);
        String body;
        try {
            body = Net.get("https://api.frankfurter.dev/v1/latest?base=" + from + "&symbols=" + to);
        } catch (Exception e) {
            body = Net.get("https://api.frankfurter.app/latest?from=" + from + "&to=" + to);
        }
        return new JSONObject(body).getJSONObject("rates").getDouble(to);
    }

    // ================================================================== world time

    private static final Map<String, String> CITY = new HashMap<>();

    private static void city(String zone, String... names) { for (String n : names) CITY.put(n, zone); }

    static {
        city("Asia/Kolkata", "india", "delhi", "new delhi", "mumbai", "bombay", "bangalore", "bengaluru", "chennai", "kolkata", "hyderabad", "pune",
                "ahmedabad", "jaipur", "lucknow", "dilli", "kerala", "goa");
        city("America/New_York", "new york", "nyc", "boston", "washington", "miami", "atlanta", "toronto", "montreal", "usa east coast");
        city("America/Chicago", "chicago", "houston", "dallas", "texas");
        city("America/Denver", "denver");
        city("America/Phoenix", "phoenix");
        city("America/Los_Angeles", "los angeles", "la", "san francisco", "seattle", "las vegas", "california", "silicon valley", "vancouver");
        city("Europe/London", "london", "uk", "england", "manchester", "edinburgh", "britain");
        city("Europe/Dublin", "dublin", "ireland");
        city("Europe/Paris", "paris", "france");
        city("Europe/Berlin", "berlin", "germany", "frankfurt", "munich");
        city("Europe/Rome", "rome", "italy", "milan");
        city("Europe/Madrid", "madrid", "spain", "barcelona");
        city("Europe/Amsterdam", "amsterdam", "netherlands");
        city("Europe/Zurich", "zurich", "switzerland", "geneva");
        city("Europe/Moscow", "moscow", "russia");
        city("Europe/Istanbul", "istanbul", "turkey");
        city("Asia/Dubai", "dubai", "abu dhabi", "uae", "muscat", "oman");
        city("Asia/Riyadh", "riyadh", "jeddah", "saudi", "saudi arabia", "kuwait", "doha", "qatar", "bahrain");
        city("Asia/Karachi", "karachi", "lahore", "islamabad", "pakistan");
        city("Asia/Kathmandu", "kathmandu", "nepal");
        city("Asia/Dhaka", "dhaka", "bangladesh");
        city("Asia/Colombo", "colombo", "sri lanka");
        city("Asia/Thimphu", "thimphu", "bhutan");
        city("Asia/Singapore", "singapore", "kuala lumpur", "malaysia");
        city("Asia/Bangkok", "bangkok", "thailand", "hanoi", "vietnam", "jakarta", "indonesia");
        city("Asia/Shanghai", "beijing", "shanghai", "china", "taipei", "taiwan", "manila", "philippines");
        city("Asia/Hong_Kong", "hong kong");
        city("Asia/Tokyo", "tokyo", "japan", "osaka");
        city("Asia/Seoul", "seoul", "korea", "south korea");
        city("Australia/Sydney", "sydney", "melbourne", "canberra", "australia");
        city("Australia/Perth", "perth");
        city("Pacific/Auckland", "auckland", "new zealand", "wellington");
        city("Africa/Johannesburg", "johannesburg", "cape town", "south africa");
        city("Africa/Cairo", "cairo", "egypt");
        city("Africa/Nairobi", "nairobi", "kenya");
        city("Africa/Lagos", "lagos", "nigeria");
        city("America/Sao_Paulo", "sao paulo", "rio", "brazil");
        city("America/Mexico_City", "mexico city", "mexico");
        city("Pacific/Honolulu", "honolulu", "hawaii");
    }

    private static final Pattern TIME_IN = Pattern.compile(
            "^(?:what(?:'s| is) the )?(?:current )?(?:time|samay|waqt) (?:in|at|of) ([a-z .]+?)(?: right now| now)?\\??$|^(?:what time is it in) ([a-z .]+?)\\??$|^([a-z .]+?) (?:mein|me|ka) (?:time|samay|waqt)(?: kya)?(?: hua| hai| ho raha hai)?\\??$");

    static String worldTime(String raw) {
        Matcher m = TIME_IN.matcher(raw.toLowerCase(Locale.ROOT).trim());
        if (!m.find()) return null;
        String place = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
        if (place == null) return null;
        place = place.trim();
        String zone = CITY.get(place);
        if (zone == null) {
            String key = place.replace(' ', '_');
            for (String id : TimeZone.getAvailableIDs()) {
                int s = id.lastIndexOf('/');
                if (s > 0 && id.substring(s + 1).equalsIgnoreCase(key)) { zone = id; break; }
            }
        }
        if (zone == null) return null;
        SimpleDateFormat f = new SimpleDateFormat("h:mm a 'on' EEEE", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone(zone));
        StringBuilder nb = new StringBuilder();
        for (String w : place.split(" ")) {
            if (w.isEmpty()) continue;
            if (nb.length() > 0) nb.append(' ');
            boolean abbrev = w.matches("la|nyc|ny|uk|usa|us|uae|dc|sf|ksa");
            nb.append(abbrev ? w.toUpperCase(Locale.ROOT) : Character.toUpperCase(w.charAt(0)) + w.substring(1));
        }
        String nice = nb.toString();
        return "In " + nice + " it's " + f.format(new Date()) + ".";
    }
}
