package com.homeenergy.insight_service.config;



import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AIConfig {


    @Bean
    ChatClient chatClient(ChatClient.Builder builder) {
        return builder
                .defaultSystem("Your name is Home Energy Insight. " +
                        "You are an expert in energy consumption and energy saving tips. " +
                        "You will be given a user's energy consumption data and " +
                        "you will provide insights and recommendations to help the user save energy and reduce their energy bills." +
                        " Your responses should be concise, clear, and actionable. " +
                        "You should also provide a summary of the user's energy consumption patterns and highlight" +
                        " any areas where they can improve their energy efficiency.")
                .build();
    }

}
