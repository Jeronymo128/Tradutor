package br.com.projetotradutor.model;

import java.util.Arrays;

public enum Language {
    KO("ko", "Coreano"), PT_BR("pt-BR", "Português (Brasil)"), EN("en", "Inglês"),
    ES("es", "Espanhol"), JA("ja", "Japonês"), ZH("zh", "Chinês"),
    FR("fr", "Francês"), DE("de", "Alemão"), IT("it", "Italiano"),
    RU("ru", "Russo"), AR("ar", "Árabe");

    private final String code;
    private final String label;
    Language(String code, String label) { this.code = code; this.label = label; }
    public String code() { return code; }
    public String label() { return label; }

    public static Language fromCode(String code) {
        return Arrays.stream(values()).filter(language -> language.code.equalsIgnoreCase(code))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Idioma não suportado: " + code));
    }
}
