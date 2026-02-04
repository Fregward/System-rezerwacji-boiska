package com.example.PitchBooking.controller;

import com.example.PitchBooking.exception.InvalidDateException;
import com.example.PitchBooking.model.PitchBooking;
import com.example.PitchBooking.service.DatabaseService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tasks")
public class PitchTaskController {

    @Autowired private DatabaseService dbService;
    private static final Logger LOGGER = LoggerFactory.getLogger(PitchTaskController.class);

    @Value("${camunda.tasklist.client.url:http://localhost:8080}")
    private String tasklistUrl;

    @Autowired
    private io.camunda.zeebe.client.ZeebeClient zeebeClient;

    // --- PROXY ENDPOINT 1: Resolve pKey to Task ID ---
    @GetMapping("/resolve")
    public ResponseEntity<?> resolveTask(@RequestParam String pKey) {
        LOGGER.info("[PROXY] Resolving task for pKey={}", pKey);
        try {
            RestClient client = RestClient.create();
            // Search for CREATED tasks specifically for this process instance
            List<Map> tasks = client.post()
                    .uri(tasklistUrl + "/v1/tasks/search")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "state", "CREATED",
                            "processInstanceKey", pKey
                    ))
                    .retrieve()
                    .body(List.class);

            if (tasks != null && !tasks.isEmpty()) {
                // Return the first available manual task for this process
                return ResponseEntity.ok(Map.of("taskId", tasks.get(0).get("id")));
            }
            return ResponseEntity.status(404).body(Map.of("error", "No active task found"));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of("error", e.getMessage()));
        }
    }

    // --- PROXY ENDPOINT 2: Fetch Task Details ---
    @GetMapping("/{taskId}")
    public ResponseEntity<?> getTaskDetails(@PathVariable String taskId) {
        LOGGER.info("[PROXY] Fetching details for task ID: {}", taskId);
        try {
            RestClient client = RestClient.create();

            // 1. Use SEARCH to ensure we get variables (GET /tasks/{id} is often limited)
            // We fetch all CREATED tasks and filter manually.
            List<Map> tasks = client.post()
                    .uri(tasklistUrl + "/v1/tasks/search")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("state", "CREATED"))
                    .retrieve()
                    .body(List.class);

            // 2. Find the specific task in the list
            Map<String, Object> task = null;
            if (tasks != null) {
                for (Map t : tasks) {
                    // Compare IDs as Strings to avoid Long/Integer mismatch issues
                    if (String.valueOf(t.get("id")).equals(taskId)) {
                        task = t;
                        break;
                    }
                }
            }

            if (task == null) {
                LOGGER.warn("Task {} not found in active task list.", taskId);
                return ResponseEntity.status(404).body(Map.of("error", "Task not found or not active"));
            }

            // 3. Process Variables
            Object varsObj = task.get("variables");
            if (varsObj instanceof Map) {
                Map<String, Object> vars = (Map<String, Object>) varsObj;
                Map<String, Object> mergedVars = new HashMap<>(vars);

                // Check if we have a bookingId to pull info from DB
                Object bidObj = vars.get("bookingId");
                if (bidObj != null && !bidObj.toString().equals("null")) {
                    try {
                        Integer bookingId = Integer.parseInt(String.valueOf(bidObj));
                        PitchBooking dbBooking = dbService.getBookingById(bookingId);

                        if (dbBooking != null) {
                            LOGGER.info("Enriching task with DB data for Booking ID: {}", bookingId);
                            mergedVars.putIfAbsent("clientEmail", dbBooking.getClientEmail());
                            mergedVars.putIfAbsent("pitchType", dbBooking.getPitchType());
                            mergedVars.putIfAbsent("requestedDate", dbBooking.getDate());
                            mergedVars.putIfAbsent("startTime", dbBooking.getStartTime());
                            mergedVars.putIfAbsent("endTime", dbBooking.getEndTime());
                        }
                    } catch (Exception e) {
                        LOGGER.error("Failed to enrich task data from DB: {}", e.getMessage());
                        // Continue without DB data rather than failing the whole request
                    }
                }

                // Helper for checkbox/radio mapping if needed
                if (vars.containsKey("isAccepted")) mergedVars.put("is_accepted", vars.get("isAccepted"));

                task.put("variables", mergedVars);
            }

            return ResponseEntity.ok(task);

        } catch (Exception e) {
            // Log the full stack trace to your console so you can see the real error
            LOGGER.error("CRITICAL ERROR in getTaskDetails", e);
            return ResponseEntity.internalServerError().body(Map.of("error", e.getMessage()));
        }
    }

    // --- PROXY ENDPOINT 3: Fetch Form Schema ---
    @GetMapping("/{formId}/schema")
    public ResponseEntity<?> getFormSchema(@PathVariable String formId,
                                           @RequestParam String processDefinitionKey) {
        try {
            RestClient client = RestClient.create();
            String schema = client.get()
                    .uri(tasklistUrl + "/v1/forms/" + formId + "?processDefinitionKey=" + processDefinitionKey)
                    .retrieve()
                    .body(String.class);
            return ResponseEntity.ok(schema);
        } catch (Exception e) {
            return ResponseEntity.status(404).body(Map.of("error", "Form schema not found"));
        }
    }

    @PostMapping("/{taskId}/complete")
    public ResponseEntity<?> completeTask(@PathVariable String taskId, @RequestBody Map<String, Object> variables) {
        try {

            if (variables != null && variables.containsKey("startTime") && variables.containsKey("endTime")) {
                String startStr = (String) variables.get("startTime");
                String endStr = (String) variables.get("endTime");

                if (startStr != null && endStr != null) {
                    LocalTime start = LocalTime.parse(startStr);
                    LocalTime end = LocalTime.parse(endStr);

                    if (end.isBefore(start) || end.equals(start)) {
                        throw new InvalidDateException("End time (" + endStr + ") cannot be before or equal to start time (" + startStr + ").");
                    }
                }
            }
            long key = Long.parseLong(taskId);
            Map<String, Object> cleanVars = new HashMap<>();

            if (variables != null) {
                variables.forEach((k, v) -> {
                    Object processedValue = v;
                    if ("true".equals(v)) processedValue = true;
                    else if ("false".equals(v)) processedValue = false;

                    cleanVars.put(k, processedValue);
                });
            }

            try {
                zeebeClient.newUserTaskCompleteCommand(key).variables(cleanVars).send().join();
            } catch (Exception e) {
                zeebeClient.newCompleteCommand(key).variables(cleanVars).send().join();
            }
            return ResponseEntity.ok(Map.of("status", "completed"));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(e.getMessage());
        }
    }
    // --- PROXY ENDPOINT 5: List Active Tasks (For Dashboard) ---
    @GetMapping
    public ResponseEntity<?> getAllTasks() {
        try {
            RestClient client = RestClient.create();
            List tasks = client.post()
                    .uri(tasklistUrl + "/v1/tasks/search")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("state", "CREATED"))
                    .retrieve()
                    .body(List.class);
            return ResponseEntity.ok(tasks);
        } catch (Exception e) {
            LOGGER.error("Failed to fetch tasks list", e);
            return ResponseEntity.internalServerError().body(List.of());
        }
    }
}