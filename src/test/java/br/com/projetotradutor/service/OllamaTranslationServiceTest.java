package br.com.projetotradutor.service;

import br.com.projetotradutor.config.TradutorProperties;
import br.com.projetotradutor.model.TranslationRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OllamaTranslationServiceTest {
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) server.stop(0);
    }

    @Test
    void translatesUsingContextAndKoreanRules() throws Exception {
        String[] requestBody = new String[1];
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/chat", exchange -> {
            requestBody[0] = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            respond(exchange, "{\"message\":{\"content\":\"Olá, professor!\"}}");
        });
        server.start();

        TradutorProperties properties = new TradutorProperties();
        properties.getOllama().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.getOllama().setModel("modelo-local");
        OllamaTranslationService service = new OllamaTranslationService(properties, new ObjectMapper());
        TranslationRequest request = new TranslationRequest("안녕하세요, 선생님!", "ko", "pt-BR",
                "Conversa formal", Map.of("선생님", "professor"), null);

        assertEquals("Olá, professor!", service.translate(request).translatedText());
        assertTrue(requestBody[0].contains("honoríficos"));
        assertTrue(requestBody[0].contains("Conversa formal"));
        assertTrue(requestBody[0].contains("선생님"));
    }

    private void respond(HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
