package com.darkneslord.dmmanager;

import jadx.api.JadxArgs;
import jadx.api.JadxDecompiler;
import jadx.api.JavaClass;
import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * "SMALI'den JAVA'ya": tek bir sınıfın (ya da tek bir metodun) smali kodunu JADX ile Java'ya çevirir.
 *
 * Yöntem, developer-krushna/Dex-Editor-Android'deki Smali2Java ile aynı fikirdir (Apache 2.0):
 * smali → tek sınıflık geçici .dex → JADX. Bütün DEX yerine yalnızca o sınıf derlendiği için hızlıdır.
 * JADX: https://github.com/skylot/jadx (Apache 2.0).
 */
final class SmaliJava {
    private SmaliJava() { }

    static String decompile(String smali, int api, File dir) throws Exception {
        File dex = DexEdit.assembleDex(smali, api, dir);
        try {
            JadxArgs args = new JadxArgs();
            args.setInputFiles(Collections.singletonList(dex));
            args.setSkipResources(true);
            args.setShowInconsistentCode(true);
            args.setThreadsCount(1);
            try (JadxDecompiler d = new JadxDecompiler(args)) {
                d.load();
                List<JavaClass> classes = d.getClasses();
                if (classes.isEmpty()) return "// Java'ya çevrilecek sınıf bulunamadı";
                return classes.get(0).getCode();
            }
        } finally {
            dex.delete();
        }
    }

    /**
     * Yalnızca bir metot: sınıf başlığı (.class/.super/.source/.implements) + o metodun gövdesi.
     * Diğer metot ve alanlar atlanır; böylece JADX sadece o metodu çevirir.
     */
    static String methodOnly(String smali, String method) {
        StringBuilder head = new StringBuilder();
        for (String line : smali.split("\n", -1)) {
            String t = line.trim();
            if (t.startsWith(".method") || t.startsWith(".field") || t.startsWith(".annotation")) break;
            head.append(line).append('\n');
        }
        return head.append('\n').append(method).append('\n').toString();
    }
}
