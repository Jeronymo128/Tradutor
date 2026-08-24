package br.com.projetotradutor.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record TranslationRequest(
        @NotBlank @Size(max = 20_000) String text,
        @NotBlank String sourceLanguage,
        @NotBlank String targetLanguage,
        @Size(max = 4_000) String context,
        Map<@Size(max = 200) String, @Size(max = 200) String> glossary,
        String model) {
}
