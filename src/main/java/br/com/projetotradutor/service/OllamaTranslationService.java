package br.com.projetotradutor.service;

import br.com.projetotradutor.config.TradutorProperties;
import br.com.projetotradutor.model.Language;
import br.com.projetotradutor.model.TranslationRequest;
import br.com.projetotradutor.model.TranslationResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

@Service
public class OllamaTranslationService {
    private final TradutorProperties properties;
    private final ObjectMapper json;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public OllamaTranslationService(TradutorProperties properties, ObjectMapper json) {
        this.properties = properties;
        this.json = json;
    }

    public TranslationResponse translate(TranslationRequest request) throws IOException, InterruptedException {
        long startedAt = System.nanoTime();
        Language source = Language.fromCode(request.sourceLanguage());
        Language target = Language.fromCode(request.targetLanguage());
        if (source == target) throw new IllegalArgumentException("Escolha idiomas diferentes.");
        String model = request.model() == null || request.model().isBlank()
                ? properties.getOllama().getModel() : request.model().strip();

        ObjectNode payload = json.createObjectNode();
        payload.put("model", model);
        payload.put("stream", false);
        payload.put("keep_alive", "10m");
        ObjectNode options = payload.putObject("options");
        options.put("temperature", 0.15);
        options.put("num_ctx", 8192);
        ArrayNode messages = payload.putArray("messages");
        messages.addObject().put("role", "system").put("content", buildPrompt(source, target, request.context(), request.glossary()));
        messages.addObject().put("role", "user").put("content", request.text().strip());

        HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(normalizedBaseUrl() + "/api/chat"))
                .timeout(Duration.ofMinutes(3)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build();
        HttpResponse<String> response = client.send(httpRequest, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) {
            throw new IOException("Ollama respondeu HTTP " + response.statusCode() + ". Confirme se o modelo está instalado.");
        }
        JsonNode content = json.readTree(response.body()).at("/message/content");
        if (!content.isTextual() || content.asText().isBlank()) throw new IOException("Ollama retornou uma resposta vazia.");
        return new TranslationResponse(cleanOutput(content.asText()), model, (System.nanoTime() - startedAt) / 1_000_000);
    }

    public boolean isReady() {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(normalizedBaseUrl() + "/api/tags"))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() / 100 == 2;
        } catch (Exception ignored) {
            return false;
        }
    }

    private String buildPrompt(Language source, Language target, String context, Map<String, String> glossary) {
        StringBuilder prompt = new StringBuilder("Você é um tradutor profissional especializado em localização.\n")
                .append("Traduza de ").append(source.label()).append(" para ").append(target.label()).append(".\n")
                .append("Responda somente com a tradução, sem explicações, aspas, títulos ou notas.\n")
                .append("Preserve significado, intenção, emoção, pontuação, parágrafos e registro. Use construções naturais no idioma final, não tradução palavra por palavra.\n")
                .append("Não invente gênero, sujeito, nomes ou fatos ausentes. Preserve ambiguidades que o contexto não resolve.\n");
        if (source == Language.KO || target == Language.KO) {
            prompt.append("No coreano, respeite honoríficos, níveis de fala, relações sociais, sujeitos elípticos e informação apresentada no fim da frase. ")
                    .append("Ao traduzir para português brasileiro, mantenha honoríficos relevantes e escolha pronomes apenas com evidência contextual.\n");
        }
        if (context != null && !context.isBlank()) {
            prompt.append("Contexto apenas para desambiguação; não o inclua na resposta: ").append(context.strip()).append("\n");
        }
        if (glossary != null && !glossary.isEmpty()) {
            prompt.append("Glossário obrigatório:\n");
            glossary.forEach((from, to) -> {
                if (from != null && to != null && !from.isBlank() && !to.isBlank()) {
                    prompt.append("- ").append(from.strip()).append(" => ").append(to.strip()).append('\n');
                }
            });
        }
        return prompt.toString();
    }

    private String normalizedBaseUrl() {
        return properties.getOllama().getBaseUrl().replaceAll("/+$", "");
    }

    private String cleanOutput(String output) {
        String result = output.strip();
        if (result.startsWith("```") && result.endsWith("```")) {
            result = result.replaceFirst("^```(?:text)?\\s*", "").replaceFirst("\\s*```$", "").strip();
        }
        return result;
    }
}
