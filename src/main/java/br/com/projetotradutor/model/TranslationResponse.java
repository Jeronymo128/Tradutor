package br.com.projetotradutor.model;

public record TranslationResponse(String translatedText, String model, long elapsedMillis) {
}
