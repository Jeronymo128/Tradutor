package br.com.projetotradutor.web;

import br.com.projetotradutor.config.TradutorProperties;
import br.com.projetotradutor.model.Language;
import br.com.projetotradutor.model.SystemStatus;
import br.com.projetotradutor.model.TranslationRequest;
import br.com.projetotradutor.model.TranslationResponse;
import br.com.projetotradutor.service.OllamaTranslationService;
import br.com.projetotradutor.service.WhisperService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class TranslationController {
    private final OllamaTranslationService translations;
    private final WhisperService whisper;
    private final TradutorProperties properties;

    public TranslationController(OllamaTranslationService translations, WhisperService whisper, TradutorProperties properties) {
        this.translations = translations;
        this.whisper = whisper;
        this.properties = properties;
    }

    @PostMapping("/translations")
    public TranslationResponse translate(@Valid @RequestBody TranslationRequest request) throws IOException, InterruptedException {
        return translations.translate(request);
    }

    @GetMapping("/languages")
    public List<Map<String, String>> languages() {
        return Arrays.stream(Language.values()).map(language -> Map.of("code", language.code(), "label", language.label())).toList();
    }

    @GetMapping("/status")
    public SystemStatus status() {
        boolean ollama = translations.isReady();
        boolean whisperReady = whisper.isReady();
        String message = ollama && whisperReady ? "Sistema local pronto"
                : !ollama ? "Ollama não está em execução"
                : "whisper.cpp ainda não está instalado";
        return new SystemStatus(ollama, whisperReady, properties.getOllama().getModel(),
                whisper.modelPath().getFileName().toString(), message);
    }
}
