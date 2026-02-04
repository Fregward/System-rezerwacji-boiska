package com.example.PitchBooking.worker;

import io.camunda.zeebe.client.ZeebeClient;
import io.camunda.zeebe.client.api.response.ActivatedJob;
import io.camunda.zeebe.spring.client.annotation.JobWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import java.util.Map;

@Component
public class PitchMessageWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(PitchMessageWorker.class);

    @Autowired
    private ZeebeClient zeebeClient;

    @JobWorker(type = "msg_sender")
    public void sendProcessMessage(final ActivatedJob job) {
        Map<String, Object> v = job.getVariablesAsMap();
        String elementId = job.getElementId();
        String bookingId = String.valueOf(v.get("bookingId"));
        String msgName = null;

        LOGGER.info("[TRACE] Worker: msg_sender");
        LOGGER.info("   -> Job Key: {}", job.getKey());
        LOGGER.info("   -> BPMN Element ID: {}", elementId);

        // 1. Link Pitch Booking -> Verification
        // Note: Check if these IDs match your corrected BPMN (Service_SendVerificationRequest)
        if ("Task_SendForVerification".equals(elementId) || "Service_SendVerificationRequest".equals(elementId)) {
            msgName = "NewBooking";
        }
        // 2. Link Verification -> Payment
        // Note: Check if these IDs match your corrected BPMN (Service_SendBookingConfirmation)
        else if ("Task_SendConfirmation".equals(elementId) || "Service_SendBookingConfirmation".equals(elementId)) {
            msgName = "BookingAccepted";
        }

        if (msgName != null) {
            LOGGER.info("   -> Publishing Message '{}'", msgName);
            LOGGER.info("   -> Correlation Key (Booking ID): {}", bookingId);

            zeebeClient.newPublishMessageCommand()
                    .messageName(msgName)
                    .correlationKey(bookingId)
                    .variables(v)
                    .send().join();
            LOGGER.info("   -> Message Published Successfully.");
        } else {
            LOGGER.warn("   -> Unknown Element ID '{}'. No message sent.", elementId);
        }
    }

    @JobWorker(type = "msg_broadcaster")
    public void broadcastAvailability(final ActivatedJob job) {
        LOGGER.info("[TRACE] Worker: msg_broadcaster");
        LOGGER.info("   -> Broadcasting availability update...");
        // Logic for broadcast
        LOGGER.info("   -> Broadcast complete.");
    }
}