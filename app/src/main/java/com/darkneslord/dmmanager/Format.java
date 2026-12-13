package com.darkneslord.dmmanager;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** XML ve smali metinlerini yeniden girintiler. */
final class Format {
    private Format() { }

    private static final Pattern XML = Pattern.compile(
            "<!--.*?-->|<!\\[CDATA\\[.*?]]>|<\\?.*?\\?>|<!DOCTYPE[^>]*>|<(?:[^<>\"']++|\"[^\"]*\"|'[^']*')*+>|[^<]+", Pattern.DOTALL);
    private static final Pattern ATTRIBUTE = Pattern.compile("[^\\s=/>]+\\s*=\\s*(?:\"[^\"]*\"|'[^']*')");

    /** Birden çok özniteliği olan etiketlerde her öznitelik ayrı satıra yazılır. */
    static String xml(String source) {
        List<String> tokens = new ArrayList<>();
        Matcher m = XML.matcher(source);
        int end = 0;
        while (m.find()) {
            if (m.start() != end) return source;
            end = m.end();
            tokens.add(m.group());
        }
        // Çözümlenemeyen metne dokunulmaz.
        if (end != source.length()) return source;
        StringBuilder out = new StringBuilder();
        int depth = 0;
        for (int i = 0; i < tokens.size(); i++) {
            String t = tokens.get(i);
            if (t.trim().isEmpty()) continue;
            if (t.startsWith("</")) depth = Math.max(0, depth - 1);
            boolean opens = t.startsWith("<") && !t.startsWith("</") && !t.startsWith("<!") && !t.startsWith("<?") && !t.endsWith("/>");
            indent(out, depth);
            if (!t.startsWith("<")) out.append(t.trim());
            else tag(out, t, depth);
            // Yalnız metin içeren öğe tek satırda kalır; metnin boşlukları korunur.
            if (opens && i + 2 < tokens.size() && !tokens.get(i + 1).startsWith("<") && tokens.get(i + 2).startsWith("</")) {
                out.append(tokens.get(i + 1)).append(tokens.get(i + 2));
                i += 2;
            } else if (opens) depth++;
            out.append('\n');
        }
        return out.toString();
    }

    private static void tag(StringBuilder out, String t, int depth) {
        if (t.startsWith("<!") || t.startsWith("<?") || t.startsWith("</")) { out.append(t); return; }
        Matcher name = Pattern.compile("^<[^\\s/>]+").matcher(t);
        if (!name.find()) { out.append(t); return; }
        List<String> attributes = new ArrayList<>();
        Matcher a = ATTRIBUTE.matcher(t);
        a.region(name.end(), t.length());
        while (a.find()) attributes.add(a.group());
        out.append(name.group());
        // Orijinaldeki gibi: ad alanları önce gelir, ilki etiketle aynı satırdadır.
        attributes.sort((x, y) -> Boolean.compare(!x.startsWith("xmlns:"), !y.startsWith("xmlns:")));
        boolean first = true;
        for (String s : attributes) {
            boolean inline = first && s.startsWith("xmlns:");
            first = false;
            if (attributes.size() > 1 && !inline) {
                out.append('\n');
                indent(out, depth + 1);
            } else out.append(' ');
            out.append(s);
        }
        out.append(t.endsWith("/>") ? " />" : ">");
    }

    private static void indent(StringBuilder out, int depth) {
        for (int i = 0; i < depth; i++) out.append("    ");
    }

    static String smali(String source) {
        StringBuilder out = new StringBuilder();
        int depth = 0;
        for (String line : source.split("\n", -1)) {
            String s = line.trim();
            if (s.startsWith("}") || s.matches("\\.end (method|annotation|subannotation|packed-switch|sparse-switch|array-data)\\b.*"))
                depth = Math.max(0, depth - 1);
            if (!s.isEmpty()) indent(out, depth);
            out.append(s).append('\n');
            if (s.matches("(\\.method|\\.annotation|\\.packed-switch|\\.sparse-switch|\\.array-data)\\b.*") || s.endsWith("{")
                    || s.contains("= .subannotation") || s.startsWith(".subannotation")) depth++;
        }
        out.setLength(out.length() - 1);
        return out.toString();
    }
}
