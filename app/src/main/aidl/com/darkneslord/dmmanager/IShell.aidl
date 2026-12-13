package com.darkneslord.dmmanager;

import android.os.ParcelFileDescriptor;

interface IShell {
    void destroy() = 16777114;
    /** Satırlar: "d/f \t boyut \t zaman \t ad"; klasör okunamazsa null. */
    List<String> list(String dir) = 1;
    ParcelFileDescriptor open(String path, boolean write) = 2;
    /** Hata yoksa boş metin, varsa komutun çıktısı. */
    String run(in String[] command) = 3;
    boolean exists(String path) = 4;
}
