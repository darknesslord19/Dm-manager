package com.darkneslord.dmmanager;

import android.app.Activity;
import java.io.File;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Klasörler arasında gezip koşula uyan bir dosya seçtirir. */
final class Chooser {
    private Chooser() { }

    static void pick(Activity a, File dir, String title, Predicate<File> wanted, Consumer<File> chosen) {
        List<File> files = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        if (dir.getParentFile() != null && !dir.getPath().equals("/storage/emulated/0")) {
            files.add(dir.getParentFile());
            labels.add("..");
        }
        File[] all = dir.listFiles();
        if (all != null) {
            Arrays.sort(all, (x, y) -> x.isDirectory() != y.isDirectory() ? (x.isDirectory() ? -1 : 1) : x.getName().compareToIgnoreCase(y.getName()));
            for (File f : all) {
                if (!f.isDirectory() && !wanted.test(f)) continue;
                files.add(f);
                labels.add(f.isDirectory() ? f.getName() + "/" : f.getName());
            }
        }
        Ui.list(a, title, labels, i -> {
            File f = files.get(i);
            if (f.isDirectory()) pick(a, f, title, wanted, chosen);
            else chosen.accept(f);
        });
    }
}
