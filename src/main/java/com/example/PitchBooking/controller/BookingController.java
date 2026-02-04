package com.example.PitchBooking.controller;

import io.camunda.zeebe.client.ZeebeClient;
import io.camunda.zeebe.client.api.response.ProcessInstanceEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/start")
public class BookingController {


    private static final Logger LOGGER = LoggerFactory.getLogger(BookingController.class);

    @Autowired
    private ZeebeClient zeebeClient;

    @PostMapping("/{processId}")
    public ResponseEntity<?> startProcess(@PathVariable String processId, @RequestBody Map<String, Object> variables) {
        LOGGER.info("--- [API] Start Process Request: {} ---", processId);
        LOGGER.debug("   -> Initial Variables: {}", variables);

        try {
            ProcessInstanceEvent event = zeebeClient.newCreateInstanceCommand()
                    .bpmnProcessId(processId)
                    .latestVersion()
                    .variables(variables)
                    .send()
                    .join();

            LOGGER.info("   -> SUCCESS. Instance Created. Key: {}, ProcessDefinitionKey: {}",
                    event.getProcessInstanceKey(), event.getProcessDefinitionKey());

            return ResponseEntity.ok(Map.of(
                    "processInstanceKey", String.valueOf(event.getProcessInstanceKey()),
                    "bpmnProcessId", event.getBpmnProcessId()
            ));

        } catch (Exception e) {
            LOGGER.error("FAILED to start process instance for " + processId, e);
            return ResponseEntity.internalServerError().body(e.getMessage());
        }
    }
}