package bin.mt.plugin.api.preference;

import bin.mt.plugin.api.LocalString;
import bin.mt.plugin.api.MTPluginContext;

/** Eklentinin ayar ekranı. */
public interface PluginPreference {
    void onBuild(MTPluginContext context, Builder builder);

    interface Builder {
        Builder setLocalString(LocalString string);
        Text addHeader(String title);
        Text addText(String title);
        Input addInput(String title, String key);
        Switch addSwitch(String title, String key);
        Options addList(String title, String key);
    }

    interface Text {
        Text summary(String summary);
        Text url(String url);
    }

    interface Input {
        Input defaultValue(String value);
        Input summary(String summary);
        Input hint(String hint);
        /** android.text.InputType bayrakları; örn. yalnızca sayı girişi için klavye türünü belirler. */
        Input inputType(int type);
    }

    interface Switch {
        Switch defaultValue(boolean value);
        Switch summary(String summary);
        Switch summaryOn(String summary);
        Switch summaryOff(String summary);
    }

    interface Options {
        Options defaultValue(String value);
        Options summary(String summary);
        Options addItem(String name, String value);
    }
}
