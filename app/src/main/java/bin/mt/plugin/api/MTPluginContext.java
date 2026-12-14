package bin.mt.plugin.api;

import android.content.Context;
import android.content.SharedPreferences;

public interface MTPluginContext {
    Context getContext();
    SharedPreferences getPreferences();
    LocalString getLocalString();
    LocalString getAssetLocalString(String name);
    String getString(String key);
}
