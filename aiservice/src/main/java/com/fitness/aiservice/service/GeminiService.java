package com.fitness.aiservice.service;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

@Service
public class GeminiService {

    private final ChatClient chatClient;

    public GeminiService(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    public String getAnswer(String SystemPrompt , String userPrompt ) {
        return chatClient.prompt()
                        .system(SystemPrompt)
                        .user(userPrompt)
                        .call()
                        .content();
    }
}
