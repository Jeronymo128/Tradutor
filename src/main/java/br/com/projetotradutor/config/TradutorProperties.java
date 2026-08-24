package br.com.projetotradutor.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "tradutor")
public class TradutorProperties {
    private final Ollama ollama = new Ollama();
    private final Whisper whisper = new Whisper();

    public Ollama getOllama() { return ollama; }
    public Whisper getWhisper() { return whisper; }

    public static class Ollama {
        private String baseUrl;
        private String model;
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
    }

    public static class Whisper {
        private String executable;
        private String model;
        private int timeoutSeconds = 90;
        public String getExecutable() { return executable; }
        public void setExecutable(String executable) { this.executable = executable; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
    }
}
