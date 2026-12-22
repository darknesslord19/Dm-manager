/*
 * Metot akış diyagramı (DOT üretimi).
 *
 * developer-krushna/Dex-Editor-Android içindeki GraphDot paketinden uyarlanmıştır
 * (DrawFlowDiagram, Method, Instruction, InstructionType, ClassInSmali).
 * Copyright 2024, developer-krushna — Special thanks to @Timscriptov.
 *
 * Redistribution and use in source and binary forms, with or without modification, are permitted
 * provided that the following conditions are met:
 *   * Redistributions of source code must retain the above copyright notice, this list of conditions
 *     and the following disclaimer.
 *   * Redistributions in binary form must reproduce the above copyright notice, this list of
 *     conditions and the following disclaimer in the documentation and/or other materials provided
 *     with the distribution.
 *   * Neither the name of developer-krushna nor the names of its contributors may be used to endorse
 *     or promote products derived from this software without specific prior written permission.
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED
 * WARRANTIES ARE DISCLAIMED. (Tam metin: assets/licenses/dex-editor-android.txt)
 *
 * DM Manager değişiklikleri: tek dosyada birleştirildi; düğüm metinleri DOT/record için kaçırılıyor
 * (`<init>`, `{`, `|` vb. grafiği bozmasın); goto/return sonrası kenarlar beyaz yerine görünmez (koyu tema);
 * renkler uygulama temasından geliyor; düğümler satır numarasıyla editöre geri dönebiliyor.
 */
package com.darkneslord.dmmanager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class FlowGraph {
    private FlowGraph() { }

    static final String GOTO = "goto", GOTO_LABEL = ":goto", CON_JUMP = "if-", CON_LABEL = ":cond", RETURN = "return", UNKNOWN = "";

    static String type(String ins) {
        if (ins.startsWith(GOTO)) return GOTO;
        if (ins.startsWith(GOTO_LABEL)) return GOTO_LABEL;
        if (ins.startsWith(CON_JUMP)) return CON_JUMP;
        if (ins.startsWith(CON_LABEL)) return CON_LABEL;
        if (ins.startsWith(RETURN)) return RETURN;
        return UNKNOWN;
    }

    static final class Ins {
        final String text, type;
        final int line;
        final List<Ins> children = new ArrayList<>(), parents = new ArrayList<>();
        Ins(String text, int line) { this.text = text; this.line = line; this.type = type(text); }
        List<Ins> childrenAbove() { List<Ins> r = new ArrayList<>(); for (Ins c : children) if (c.line < line) r.add(c); return r; }
        List<Ins> parentsAbove() { List<Ins> r = new ArrayList<>(); for (Ins p : parents) if (p.line < line) r.add(p); return r; }
    }

    /** Bir metodun dallanma iskeleti: etiketler, if-*, goto, return. */
    static List<Ins> parse(String methodSmali, int firstLine) {
        List<Ins> out = new ArrayList<>();
        Map<String, Ins> labels = new HashMap<>();
        Map<String, List<Ins>> waiting = new HashMap<>();
        String[] lines = methodSmali.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].trim();
            if (t.isEmpty() || t.startsWith(".method") || t.startsWith(".end method")) continue;
            Ins ins = new Ins(t, firstLine + i);
            switch (ins.type) {
                case GOTO_LABEL:
                case CON_LABEL: {
                    if (labels.containsKey(t)) continue; // aynı etiket iki kez: ikinciyi yok say
                    List<Ins> w = waiting.remove(t);
                    if (w != null) for (Ins from : w) { from.children.add(ins); ins.parents.add(from); }
                    labels.put(t, ins);
                    out.add(ins);
                    break;
                }
                case GOTO:
                case CON_JUMP: {
                    int c = t.indexOf(':');
                    if (c < 0) continue;
                    String label = t.substring(c).trim();
                    Ins target = labels.get(label);
                    if (target != null) { ins.children.add(target); target.parents.add(ins); }
                    else waiting.computeIfAbsent(label, k -> new ArrayList<>()).add(ins);
                    out.add(ins);
                    break;
                }
                case RETURN:
                    out.add(ins);
                    break;
                default:
                    break;
            }
        }
        return out;
    }

    /** DOT çizgesi; renkler #rrggbb. */
    static String dot(List<Ins> list, String fill, String text, String line, String returnFill) {
        StringBuilder d = new StringBuilder("digraph G {\n");
        d.append("\tgraph [bgcolor=\"transparent\", nodesep=0.35, ranksep=0.45];\n");
        d.append("\tnode [shape=record, fontname=\"monospace\", fontsize=11, style=filled, fillcolor=\"").append(fill)
                .append("\", color=\"").append(line).append("\", fontcolor=\"").append(text).append("\"];\n");
        d.append("\tedge [color=\"").append(text).append("\", arrowsize=0.7];\n");
        d.append("\tstart [label=\"başla\", shape=oval, style=filled, fillcolor=\"#43a047\", fontcolor=\"white\", color=\"#43a047\"];\n");
        if (list.isEmpty()) {
            d.append("\tend [label=\"dallanma yok\", shape=oval];\n\tstart -> end;\n}");
            return d.toString();
        }
        for (int i = 0; i < list.size(); i++) {
            Ins ins = list.get(i);
            d.append("\tnode_").append(ins.line).append(" [label=\"<f0> ").append(ins.line).append("|<f1> ").append(escape(ins.text)).append("\"")
                    .append(ins.type.equals(RETURN) ? ", fillcolor=\"" + returnFill + "\", fontcolor=\"#241900\"" : "").append("];\n");
            if (i == 0) { d.append("\tstart -> node_").append(ins.line).append(";\n"); continue; }
            Ins prev = list.get(i - 1);
            // Düz akış: if sonrası (koşul tutmazsa) kırmızı; goto/return sonrası akış yok.
            if (prev.type.equals(GOTO) || prev.type.equals(RETURN))
                d.append("\tnode_").append(prev.line).append(" -> node_").append(ins.line).append(" [style=invis];\n");
            else d.append(edge(prev.line, ins.line, prev.type.equals(CON_JUMP) ? "#e4564a" : text));
            for (Ins c : ins.childrenAbove()) d.append(edge(ins.line, c.line, ins.type.equals(CON_JUMP) ? "#43a047" : "#f59e0b"));
            for (Ins p : ins.parentsAbove()) d.append(edge(p.line, ins.line, p.type.equals(CON_JUMP) ? "#43a047" : "#f59e0b"));
        }
        return d.append("}").toString();
    }

    private static String edge(int from, int to, String color) {
        return "\tnode_" + from + " -> node_" + to + " [color=\"" + color + "\"];\n";
    }

    /** record etiketi içinde özel anlamı olan karakterler. */
    private static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) {
            if ("\\\"{}|<>".indexOf(ch) >= 0) b.append('\\');
            b.append(ch);
        }
        return b.toString();
    }

    static List<String> kinds() { return Arrays.asList(GOTO, GOTO_LABEL, CON_JUMP, CON_LABEL, RETURN); }
}
