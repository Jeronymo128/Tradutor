package br.com.projetotradutor.web;

import br.com.projetotradutor.model.TranslationRequest;
import br.com.projetotradutor.model.TranslationResponse;
import br.com.projetotradutor.service.OllamaTranslationService;
import br.com.projetotradutor.service.WhisperService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

import jakarta.annotation.PreDestroy;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class LiveCaptionHandler extends AbstractWebSocketHandler {
    private static final int MAX_AUDIO_BYTES = 16_000 * 2 * 12;
    private final WhisperService whisper;
    private final OllamaTranslationService translations;
    private final ObjectMapper json;
    private final Map<String, SessionState> states = new ConcurrentHashMap<>();
    private final ExecutorService workers = Executors.newFixedThreadPool(Math.max(2, Runtime.getRuntime().availableProcessors() / 3));

    public LiveCaptionHandler(WhisperService whisper, OllamaTranslationService translations, ObjectMapper json) {
        this.whisper = whisper;
        this.translations = translations;
        this.json = json;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        states.put(session.getId(), new SessionState());
        send(session, Map.of("type", "connected", "message", "Canal local conectado"));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        Map<String, Object> config = json.readValue(message.getPayload(), new TypeReference<>() { });
        SessionState state = states.get(session.getId());
        if (state == null) return;
        state.sourceLanguage = string(config.getOrDefault("sourceLanguage", "ko"));
        state.targetLanguage = string(config.getOrDefault("targetLanguage", "pt-BR"));
        state.context = string(config.getOrDefault("context", ""));
        Object glossary = config.get("glossary");
        state.glossary = glossary instanceof Map<?, ?> map ? safeStringMap(map) : Map.of();
        send(session, Map.of("type", "configured", "message", "Pronto para ouvir"));
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) throws Exception {
        SessionState state = states.get(session.getId());
        if (state == null) return;
        if (!state.processing.compareAndSet(false, true)) {
            send(session, Map.of("type", "busy", "message", "Aguardando o segmento anterior"));
            return;
        }
        ByteBuffer payload = message.getPayload();
        if (payload.remaining() > MAX_AUDIO_BYTES) {
            state.processing.set(false);
            send(session, Map.of("type", "error", "message", "Segmento de áudio muito longo."));
            return;
        }
        byte[] pcm = new byte[payload.remaining()];
        payload.get(pcm);
        send(session, Map.of("type", "processing", "message", "Entendendo a fala…"));
        workers.submit(() -> processSegment(session, state, pcm));
    }

    private void processSegment(WebSocketSession session, SessionState state, byte[] pcm) {
        try {
            String transcript = whisper.transcribePcm(pcm, state.sourceLanguage);
            if (transcript.isBlank()) {
                send(session, Map.of("type", "silence", "message", "Nenhuma fala detectada"));
                return;
            }
            send(session, Map.of("type", "transcript", "sourceText", transcript));
            TranslationRequest request = new TranslationRequest(transcript, state.sourceLanguage, state.targetLanguage,
                    state.contextWithHistory(), state.glossary, null);
            TranslationResponse translated = translations.translate(request);
            state.remember(transcript, translated.translatedText());
            send(session, Map.of("type", "caption", "sourceText", transcript,
                    "translatedText", translated.translatedText(), "elapsedMillis", translated.elapsedMillis()));
        } catch (Exception exception) {
            sendQuietly(session, Map.of("type", "error", "message",
                    exception.getMessage() == null ? "Falha ao processar o áudio." : exception.getMessage()));
        } finally {
            state.processing.set(false);
            sendQuietly(session, Map.of("type", "ready", "message", "Ouvindo…"));
        }
    }

    private void send(WebSocketSession session, Object payload) throws Exception {
        if (!session.isOpen()) return;
        synchronized (session) {
            session.sendMessage(new TextMessage(json.writeValueAsString(payload)));
        }
    }

    private void sendQuietly(WebSocketSession session, Object payload) {
        try { send(session, payload); } catch (Exception ignored) { }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        states.remove(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        states.remove(session.getId());
    }

    @PreDestroy
    void shutdown() { workers.shutdownNow(); }

    private String string(Object value) { return value == null ? "" : value.toString().strip(); }

    private Map<String, String> safeStringMap(Map<?, ?> map) {
        Map<String, String> result = new LinkedHashMap<>();
        map.forEach((key, value) -> {
            if (key != null && value != null && result.size() < 100) result.put(key.toString(), value.toString());
        });
        return result;
    }

    private static final class SessionState {
        private String sourceLanguage = "ko";
        private String targetLanguage = "pt-BR";
        private String context = "";
        private Map<String, String> glossary = Map.of();
        private final AtomicBoolean processing = new AtomicBoolean();
        private final ArrayDeque<String> history = new ArrayDeque<>();

        private synchronized void remember(String original, String translated) {
            history.addLast(original + " => " + translated);
            while (history.size() > 4) history.removeFirst();
        }

        private synchronized String contextWithHistory() {
            if (history.isEmpty()) return context;
            return context + "\nFalas anteriores para manter coerência:\n" + String.join("\n", history);
        }
    }
}
