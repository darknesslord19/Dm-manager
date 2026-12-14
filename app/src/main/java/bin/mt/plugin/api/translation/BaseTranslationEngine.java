package bin.mt.plugin.api.translation;

import bin.mt.plugin.api.MTPluginContext;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/** Çeviri (ya da şifreleme / çözme) motoru. */
public abstract class BaseTranslationEngine {
    private MTPluginContext context;

    public final void attach(MTPluginContext context) {
        this.context = context;
        init();
    }

    public MTPluginContext getContext() { return context; }

    protected void init() { }

    public abstract String name();

    public abstract List<String> loadSourceLanguages();

    public abstract List<String> loadTargetLanguages(String sourceLanguage);

    public String getLanguageDisplayName(String language) {
        if (language.equals("auto")) return "Otomatik";
        if (!language.matches("[a-z]{2,3}([-_][A-Za-z]{2,4})?")) return language;
        String name = Locale.forLanguageTag(language.replace('_', '-')).getDisplayName(new Locale("tr"));
        return name.isEmpty() ? language : name;
    }

    public void onStart() { }

    public abstract String translate(String text, String sourceLanguage, String targetLanguage) throws IOException;

    public void onFinish() { }

    public boolean onError(Exception e) { return false; }
}
