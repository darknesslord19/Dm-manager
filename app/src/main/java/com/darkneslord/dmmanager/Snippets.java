package com.darkneslord.dmmanager;

import java.util.*;

/** Smali imzalarından kopyalanacak kod parçaları. Tür: "La/b/C;", alan: "ad:T", metot: "ad(..)R". */
final class Snippets {
    private Snippets() { }

    static List<String> params(String desc) {
        List<String> r = new ArrayList<>();
        for (int i = desc.indexOf('(') + 1; desc.charAt(i) != ')'; ) {
            int start = i;
            while (desc.charAt(i) == '[') i++;
            i = desc.charAt(i) == 'L' ? desc.indexOf(';', i) + 1 : i + 1;
            r.add(desc.substring(start, i));
        }
        return r;
    }

    static String java(String t) {
        int arrays = 0;
        while (t.charAt(arrays) == '[') arrays++;
        String s = t.substring(arrays);
        switch (s.charAt(0)) {
            case 'Z': s = "boolean"; break;
            case 'B': s = "byte"; break;
            case 'C': s = "char"; break;
            case 'S': s = "short"; break;
            case 'I': s = "int"; break;
            case 'J': s = "long"; break;
            case 'F': s = "float"; break;
            case 'D': s = "double"; break;
            case 'V': s = "void"; break;
            default: s = s.substring(1, s.length() - 1).replace('/', '.');
        }
        for (int i = 0; i < arrays; i++) s += "[]";
        return s;
    }

    private static String simple(String type) {
        String n = java(type);
        return n.substring(n.lastIndexOf('.') + 1).replaceAll("[^A-Za-z0-9_]", "_");
    }

    private static String op(String base, String t) {
        switch (t.charAt(0)) {
            case 'J': case 'D': return base + "-wide";
            case 'L': case '[': return base + "-object";
            case 'Z': return base + "-boolean";
            case 'B': return base + "-byte";
            case 'C': return base + "-char";
            case 'S': return base + "-short";
            default: return base;
        }
    }

    static String get(String type, String field, boolean isStatic) {
        String t = field.substring(field.indexOf(':') + 1);
        return isStatic ? op("sget", t) + " v0, " + type + "->" + field : op("iget", t) + " v0, v1, " + type + "->" + field;
    }

    static String put(String type, String field, boolean isStatic) {
        String t = field.substring(field.indexOf(':') + 1);
        return isStatic ? op("sput", t) + " v0, " + type + "->" + field : op("iput", t) + " v0, v1, " + type + "->" + field;
    }

    /** access: metodun ".method" satırındaki sözcükleri. */
    static String invoke(String type, String method, String access, boolean isInterface) {
        boolean isStatic = access.contains(" static ");
        String kind = isStatic ? "static" : access.contains(" private ") || method.startsWith("<init>") ? "direct"
                : isInterface ? "interface" : "virtual";
        int count = isStatic ? 0 : 1;
        for (String p : params(method)) count += p.equals("J") || p.equals("D") ? 2 : 1;
        StringBuilder regs = new StringBuilder();
        for (int i = 0; i < count; i++) regs.append(i > 0 ? ", v" : "v").append(i);
        String code = count > 5 ? "invoke-" + kind + "/range {v0 .. v" + (count - 1) + "}" : "invoke-" + kind + " {" + regs + "}";
        code += ", " + type + "->" + method;
        String r = method.substring(method.indexOf(')') + 1);
        if (!r.equals("V")) code += "\n\n" + op("move-result", r) + " v0";
        return code;
    }

    static String fridaClass(String type) { return "var " + simple(type) + " = Java.use('" + java(type) + "');"; }

    static String fridaField(String type, String field) {
        return fridaClass(type) + "\nvar value = " + simple(type) + "." + field.substring(0, field.indexOf(':')) + ".value;";
    }

    static String fridaMethod(String type, String method) {
        String name = method.substring(0, method.indexOf('('));
        if (name.equals("<init>")) name = "$init";
        StringBuilder types = new StringBuilder(), args = new StringBuilder();
        int i = 0;
        for (String p : params(method)) {
            String n = p.startsWith("[") ? p.replace('/', '.') : java(p);
            types.append(i > 0 ? ", '" : "'").append(n).append('\'');
            args.append(i > 0 ? ", a" : "a").append(i++);
        }
        String c = simple(type);
        return fridaClass(type) + "\n" + c + "['" + name + "'].overload(" + types + ").implementation = function (" + args + ") {\n"
                + "    return this['" + name + "'](" + args + ");\n};";
    }

    static String xposedClass(String type) { return "XposedHelpers.findClass(\"" + java(type) + "\", lpparam.classLoader);"; }

    static String xposedField(String type, String field, boolean isStatic) {
        String t = field.substring(field.indexOf(':') + 1), name = field.substring(0, field.indexOf(':'));
        String k = "ZBCSIJFD".indexOf(t.charAt(0)) >= 0 ? java(t).substring(0, 1).toUpperCase(Locale.ROOT) + java(t).substring(1) : "Object";
        return isStatic ? "XposedHelpers.getStatic" + k + "Field(" + "XposedHelpers.findClass(\"" + java(type) + "\", lpparam.classLoader), \"" + name + "\");"
                : "XposedHelpers.get" + k + "Field(object, \"" + name + "\");";
    }

    static String xposedMethod(String type, String method) {
        String name = method.substring(0, method.indexOf('('));
        boolean init = name.equals("<init>");
        StringBuilder s = new StringBuilder("XposedHelpers.findAndHook").append(init ? "Constructor" : "Method")
                .append("(\"").append(java(type)).append("\", lpparam.classLoader, ");
        if (!init) s.append('"').append(name).append("\", ");
        for (String p : params(method))
            s.append(p.startsWith("L") && !p.startsWith("Ljava/lang/") ? "\"" + java(p) + "\"" : java(p).replace("java.lang.", "") + ".class").append(", ");
        return s.append("new XC_MethodHook() {\n    @Override protected void beforeHookedMethod(MethodHookParam param) throws Throwable { }\n"
                + "    @Override protected void afterHookedMethod(MethodHookParam param) throws Throwable { }\n});").toString();
    }
}
