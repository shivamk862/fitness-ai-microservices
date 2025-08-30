package com.fitness.aiservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fitness.aiservice.model.Activity;
import com.fitness.aiservice.model.Recommendation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class ActivityAIService {

    private final GeminiService geminiService;
    private final MemoryService memoryService; // Injected RAG service

    public Recommendation generateRecommendation(Activity activity) {
        String userId = activity.getUserId();

        // 1. RETRIEVE: Get relevant history from our vector store.
        log.info("RAG Step: Retrieving relevant history for user: {}", userId);
        String currentActivityQuery = String.format("User activity type: %s", activity.getType());
        String history = memoryService.retrieveRelevantHistory(userId, currentActivityQuery, 3); // Get top 3 similar activities
        log.info("RAG Step: Retrieved History: {}",history);

        // 2. AUGMENT: Create prompts enriched with the retrieved history.
        log.info("RAG Step: Augmenting prompts with history.");
        String systemPrompt = createSystemPromptForActivity();
        String userPrompt = createUserPrompt(activity, history); // Pass history to the user prompt

        // 3. GENERATE: Call the AI with the rich, contextual prompt.
        String aiResponse = geminiService.getAnswer(systemPrompt, userPrompt);
        log.info("RESPONSE FROM AI: {} ", aiResponse);
        Recommendation recommendation = processAiResponse(activity, aiResponse);

        // 4. SAVE: After a successful generation, save the current activity for future context.
        log.info("RAG Step: Saving current activity to long-term memory for user: {}", userId);
        memoryService.saveActivity(userId, activity);

        return recommendation;
    }

    private Recommendation processAiResponse(Activity activity, String aiResponse) {
        try {

            String cleanedResponse = aiResponse
                    .replaceAll("(?s)^```json\\s*", "")
                    .replaceAll("(?s)\\s*```$", "")
                    .trim();

            ObjectMapper mapper = new ObjectMapper();
            JsonNode rootNode = mapper.readTree(cleanedResponse);

            // Parse analysis
            JsonNode analysisNode = rootNode.path("analysis");

            StringBuilder fullAnalysis = new StringBuilder();
            addAnalysisSection(fullAnalysis, analysisNode, "overall", "Overall:");
            addAnalysisSection(fullAnalysis, analysisNode, "pace", "Pace:");
            addAnalysisSection(fullAnalysis, analysisNode, "heartRate", "Heart Rate:");
            addAnalysisSection(fullAnalysis, analysisNode, "caloriesBurned", "Calories:");

            List<String> improvements = extractImprovements(rootNode.path("improvements"));
            List<String> suggestions = extractSuggestions(rootNode.path("suggestions"));
            List<String> safety = extractSafetyGuidelines(rootNode.path("safety"));

            return Recommendation.builder()
                    .activityId(activity.getId())
                    .userId(activity.getUserId())
                    .activityType(activity.getType())
                    .recommendation(fullAnalysis.toString().trim())
                    .improvements(improvements)
                    .suggestions(suggestions)
                    .safety(safety)
                    .createdAt(LocalDateTime.now())
                    .build();

        } catch (Exception e) {
            log.error("Failed to parse AI response", e);
            return createDefaultRecommendation(activity);
        }
    }

    private Recommendation createDefaultRecommendation(Activity activity) {
        return Recommendation.builder()
                .activityId(activity.getId())
                .userId(activity.getUserId())
                .activityType(activity.getType())
                .recommendation("Unable to generate detailed analysis")
                .improvements(Collections.singletonList("Continue with your current routine"))
                .suggestions(Collections.singletonList("Consider consulting a fitness professional"))
                .safety(Arrays.asList(
                        "Always warm up before exercise",
                        "Stay hydrated",
                        "Listen to your body"
                ))
                .createdAt(LocalDateTime.now())
                .build();
    }

    private List<String> extractSafetyGuidelines(JsonNode safetyNode) {
        List<String> safety = new ArrayList<>();
        if (safetyNode.isArray()) {
            safetyNode.forEach(item -> safety.add(item.asText()));
        }
        return safety.isEmpty() ?
                Collections.singletonList("Follow general safety guidelines") :
                safety;
    }

    private List<String> extractSuggestions(JsonNode suggestionsNode) {
        List<String> suggestions = new ArrayList<>();
        if (suggestionsNode.isArray()) {
            suggestionsNode.forEach(suggestion -> {
                String workout = suggestion.path("workout").asText();
                String description = suggestion.path("description").asText();
                suggestions.add(String.format("%s: %s", workout, description));
            });
        }
        return suggestions.isEmpty() ?
                Collections.singletonList("No specific suggestions provided") :
                suggestions;
    }

    private List<String> extractImprovements(JsonNode improvementsNode) {
        List<String> improvements = new ArrayList<>();
        if (improvementsNode.isArray()) {
            improvementsNode.forEach(improvement -> {
                String area = improvement.path("area").asText();
                String detail = improvement.path("recommendation").asText();
                improvements.add(String.format("%s: %s", area, detail));
            });
        }
        return improvements.isEmpty() ?
                Collections.singletonList("No specific improvements provided") :
                improvements;
    }

    private void addAnalysisSection(StringBuilder fullAnalysis, JsonNode analysisNode, String key, String prefix) {
        if (!analysisNode.path(key).isMissingNode()) {
            fullAnalysis.append(prefix)
                    .append(" ")
                    .append(analysisNode.path(key).asText())
                    .append("\n\n");
        }
    }


    private String createSystemPromptForActivity() {
        return """
                You are a world-class, data-driven fitness AI coach.
                Analyze the user's latest fitness activity in the context of their relevant past activities.
                Your goal is to identify trends, progress, and areas for improvement.
                Provide a detailed analysis in the following EXACT JSON format:
                {
                  "analysis": {
                    "overall": "Overall analysis here, comparing the current activity to their history.",
                    "pace": "Pace analysis here.",
                    "heartRate": "Heart rate analysis here.",
                    "caloriesBurned": "Calories analysis here."
                  },
                  "improvements": [
                    { "area": "Area name", "recommendation": "Detailed recommendation." }
                  ],
                  "suggestions": [
                    { "workout": "Workout name", "description": "Detailed workout description." }
                  ],
                  "safety": [ "Safety point 1", "Safety point 2" ]
                }
                
                Base your analysis on both the current activity and the provided history.
                Ensure the response is ONLY the JSON object, without any extra text or markdown.
                """;
    }

    private String createUserPrompt(Activity activity, String history) {
        return String.format("""
        Here is the user's data for analysis.
        
        **USER'S RELEVANT PAST ACTIVITIES:**
        ---
        %s
        ---
        
        **LATEST ACTIVITY TO ANALYZE:**
        - Activity Type: %s
        - Duration: %d minutes
        - Calories Burned: %d
        - Additional Metrics: %s
        """,
                history,
                activity.getType(),
                activity.getDuration(),
                activity.getCaloriesBurned(),
                activity.getAdditionalMetrics()
        );
    }
}