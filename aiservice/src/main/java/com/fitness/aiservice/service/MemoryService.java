package com.fitness.aiservice.service;

import com.fitness.aiservice.model.Activity; // You need to import your Activity model
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class MemoryService {

    private final VectorStore vectorStore;

    // We inject the VectorStore, which Spring AI auto-configures for pgvector
    public MemoryService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    /**
     * Converts an Activity into a Document and saves its embedding to the vector store.
     * @param userId The ID of the user who performed the activity.
     * @param activity The activity object.
     */
    public void saveActivity(String userId, Activity activity) {
        // 1. Create a descriptive text from the activity
        String activityText = String.format(
            "Activity Type: %s, Duration: %d minutes, Calories Burned: %d, Additional Metrics: %s",
            activity.getType(),
            activity.getDuration(),
            activity.getCaloriesBurned(),
            activity.getAdditionalMetrics()
        );

        // 2. Create a Document with text and metadata
        // Metadata is crucial for filtering results per user
        Document document = new Document(activityText, Map.of("userId", userId));

        // 3. Add the document to the vector store. Spring AI handles embedding.
        vectorStore.add(List.of(document));
    }

    /**
     * Finds the top K most similar past activities for a given user.
     * @param userId The ID of the user to search for.
     * @param queryText A text description of the current activity to find similar ones.
     * @param topK The number of similar activities to return.
     * @return A formatted string of the user's relevant activity history.
     */
    public String retrieveRelevantHistory(String userId, String queryText, int topK) {
        // Use SearchRequest to filter by metadata (userId)
        SearchRequest request = SearchRequest.builder()
                .query(queryText)
                .topK(topK)
                .filterExpression("userId == '" + userId + "'")
                .build();

        List<Document> similarDocuments = vectorStore.similaritySearch(request);

        if (similarDocuments.isEmpty()) {
            return "No relevant past activities found.";
        }

        // Format the results into a single string for the prompt
        return similarDocuments.stream()
                .map(Document::getText)
                .collect(Collectors.joining("\n---\n"));
    }
}