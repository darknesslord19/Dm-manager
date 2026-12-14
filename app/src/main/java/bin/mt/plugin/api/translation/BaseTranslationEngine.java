package bin.mt.plugin.api.translation;

import bin.mt.plugin.api.MTPluginContext;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/** Çeviri (ya da şifreleme / çözme) motoru. */
public abstract class BaseTranslationEngine {
    private final Configuration configuration;
    private MTPluginContext context;

    /** Varsayılan yapılandırma. */
    public BaseTranslationEngine() {
        this.configuration = new ConfigurationBuilder().setAutoRepairFormatControlError(true).build();
    }

    /** Özel yapılandırma. */
    public BaseTranslationEngine(Configuration configuration) {
        this.configuration = configuration;
    }

    public final void attach(MTPluginContext context) {
        this.context = context;
        init();
    }

    public MTPluginContext getContext() { return context; }

    public Configuration getConfiguration() { return configuration; }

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

    /** Eklentinin davranışını tarif eden yapılandırma; ConfigurationBuilder ile oluşturulur. */
    public static final class Configuration {
        public final boolean acceptTranslated;
        public final boolean forceNotToSkipTranslated;
        public final boolean targetLanguageMutable;
        public final boolean autoRepairFormatControlError;
        public final boolean disableAutoHideLanguage;

        Configuration(boolean acceptTranslated, boolean forceNotToSkipTranslated, boolean targetLanguageMutable,
                      boolean autoRepairFormatControlError, boolean disableAutoHideLanguage) {
            this.acceptTranslated = acceptTranslated;
            this.forceNotToSkipTranslated = forceNotToSkipTranslated;
            this.targetLanguageMutable = targetLanguageMutable;
            this.autoRepairFormatControlError = autoRepairFormatControlError;
            this.disableAutoHideLanguage = disableAutoHideLanguage;
        }
    }

    public static final class ConfigurationBuilder {
        private boolean acceptTranslated;
        private boolean forceNotToSkipTranslated;
        private boolean targetLanguageMutable;
        private boolean autoRepairFormatControlError;
        private boolean disableAutoHideLanguage;

        /** Daha önce çevrilmiş metnin tekrar çevrilmesi istendiğinde orijinali mi yoksa çeviri sonucu mu gönderilsin. Varsayılan false. */
        public ConfigurationBuilder setAcceptTranslated(boolean acceptTranslated) {
            this.acceptTranslated = acceptTranslated;
            return this;
        }

        /** "Çevrilmiş olanları atla" seçeneğini arayüzden gizleyip her zaman kapalı tutar. Varsayılan false. */
        public ConfigurationBuilder setForceNotToSkipTranslated(boolean forceNotToSkipTranslated) {
            this.forceNotToSkipTranslated = forceNotToSkipTranslated;
            return this;
        }

        /** Hedef dil listesi kaynak dile göre değişiyorsa true verilir. Varsayılan false. */
        public ConfigurationBuilder setTargetLanguageMutable(boolean targetLanguageMutable) {
            this.targetLanguageMutable = targetLanguageMutable;
            return this;
        }

        /** %s gibi biçim denetleyicilerin çeviri sırasında bozulmasını otomatik onarır. Varsayılan false. */
        public ConfigurationBuilder setAutoRepairFormatControlError(boolean autoRepairFormatControlError) {
            this.autoRepairFormatControlError = autoRepairFormatControlError;
            return this;
        }

        /** Kaynak/hedef dillerin kullanıcı tarafından otomatik gizlenmesini kapatır. Varsayılan false. */
        public ConfigurationBuilder setDisableAutoHideLanguage(boolean disableAutoHideLanguage) {
            this.disableAutoHideLanguage = disableAutoHideLanguage;
            return this;
        }

        public Configuration build() {
            return new Configuration(acceptTranslated, forceNotToSkipTranslated, targetLanguageMutable,
                    autoRepairFormatControlError, disableAutoHideLanguage);
        }
    }
}
