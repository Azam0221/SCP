package com.example.scp.config;

import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class AIModelConfig {

    @Value("${ai.model.api.key}")
    private String apiKey;

    @Bean
    public ChatLanguageModel AIChatModel() {
        return GoogleAiGeminiChatModel.builder()
                .apiKey(apiKey)
                .modelName("gemini-3.5-flash-lite")
                .temperature(0.0)
                .timeout(Duration.ofSeconds(120))
                .build();
    }
}

