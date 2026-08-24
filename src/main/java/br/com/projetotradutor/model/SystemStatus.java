package br.com.projetotradutor.model;

public record SystemStatus(boolean ollamaReady, boolean whisperReady, String ollamaModel,
                           String whisperModel, String message) {
}
