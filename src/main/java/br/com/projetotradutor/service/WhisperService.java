package br.com.projetotradutor.service;

import br.com.projetotradutor.config.TradutorProperties;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
public class WhisperService {
    private static final int SAMPLE_RATE = 16_000;
    private final TradutorProperties properties;

    public WhisperService(TradutorProperties properties) {
        this.properties = properties;
    }

    public boolean isReady() {
        return Files.isRegularFile(executablePath()) && Files.isRegularFile(modelPath());
    }

    public String transcribePcm(byte[] pcm16, String language) throws IOException, InterruptedException {
        if (!isReady()) throw new IllegalStateException("whisper.cpp ainda não está configurado. Execute scripts/setup-local.ps1.");
        if (pcm16.length < SAMPLE_RATE) return "";

        Path workDir = Files.createTempDirectory("tradutor-audio-");
        Path waveFile = workDir.resolve("audio.wav");
        Path outputBase = workDir.resolve("transcricao");
        Path logFile = workDir.resolve("whisper.log");
        try {
            Files.write(waveFile, toWave(pcm16));
            List<String> command = new ArrayList<>();
            command.add(executablePath().toString());
            command.addAll(List.of("-m", modelPath().toString(), "-f", waveFile.toString(),
                    "-l", baseLanguage(language), "-nt", "-otxt", "-of", outputBase.toString()));
            Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(logFile.toFile()).start();
            boolean completed = process.waitFor(properties.getWhisper().getTimeoutSeconds(), TimeUnit.SECONDS);
            if (!completed) {
                process.destroyForcibly();
                throw new IOException("A transcrição local excedeu " + Duration.ofSeconds(properties.getWhisper().getTimeoutSeconds()).toSeconds() + " segundos.");
            }
            Path transcript = Path.of(outputBase + ".txt");
            if (process.exitValue() != 0 || !Files.isRegularFile(transcript)) {
                String log = Files.isRegularFile(logFile) ? Files.readString(logFile) : "sem detalhes";
                throw new IOException("whisper.cpp falhou: " + lastLines(log, 5));
            }
            return cleanTranscript(Files.readString(transcript));
        } finally {
            deleteQuietly(workDir);
        }
    }

    public Path executablePath() { return Path.of(properties.getWhisper().getExecutable()).toAbsolutePath().normalize(); }
    public Path modelPath() { return Path.of(properties.getWhisper().getModel()).toAbsolutePath().normalize(); }

    private byte[] toWave(byte[] pcm) {
        ByteBuffer wave = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        wave.put("RIFF".getBytes()).putInt(36 + pcm.length).put("WAVE".getBytes());
        wave.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1);
        wave.putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2).putShort((short) 2).putShort((short) 16);
        wave.put("data".getBytes()).putInt(pcm.length).put(pcm);
        return wave.array();
    }

    private String baseLanguage(String language) {
        int separator = language.indexOf('-');
        return separator < 0 ? language : language.substring(0, separator);
    }

    private String cleanTranscript(String transcript) {
        return transcript.replace("[BLANK_AUDIO]", "").replace("[Música]", "")
                .replace("[Music]", "").replaceAll("\\s+", " ").strip();
    }

    private String lastLines(String value, int count) {
        String[] lines = value.split("\\R");
        int start = Math.max(0, lines.length - count);
        return String.join(" | ", java.util.Arrays.copyOfRange(lines, start, lines.length));
    }

    private void deleteQuietly(Path directory) {
        try (var paths = Files.walk(directory)) {
            paths.sorted((a, b) -> b.compareTo(a)).forEach(path -> {
                try { Files.deleteIfExists(path); } catch (IOException ignored) { }
            });
        } catch (IOException ignored) { }
    }
}
