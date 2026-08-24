package br.com.projetotradutor.web;

import br.com.projetotradutor.config.TradutorProperties;
import br.com.projetotradutor.model.TranslationRequest;
import br.com.projetotradutor.model.TranslationResponse;
import br.com.projetotradutor.service.OllamaTranslationService;
import br.com.projetotradutor.service.WhisperService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TranslationController.class)
class TranslationControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean OllamaTranslationService translations;
    @MockitoBean WhisperService whisper;
    @MockitoBean TradutorProperties properties;

    @Test
    void listsSupportedLanguages() throws Exception {
        mvc.perform(get("/api/languages")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("ko"))
                .andExpect(jsonPath("$[1].code").value("pt-BR"));
    }

    @Test
    void translatesValidText() throws Exception {
        when(translations.translate(any(TranslationRequest.class)))
                .thenReturn(new TranslationResponse("Olá!", "local", 12));
        mvc.perform(post("/api/translations").contentType("application/json")
                        .content("{\"text\":\"안녕!\",\"sourceLanguage\":\"ko\",\"targetLanguage\":\"pt-BR\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.translatedText").value("Olá!"));
    }

    @Test
    void rejectsBlankText() throws Exception {
        mvc.perform(post("/api/translations").contentType("application/json")
                        .content("{\"text\":\"\",\"sourceLanguage\":\"ko\",\"targetLanguage\":\"pt-BR\"}"))
                .andExpect(status().isBadRequest());
    }
}
