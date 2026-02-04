package com.example.PitchBooking.worker;

import com.example.PitchBooking.service.DatabaseService;
import io.camunda.zeebe.client.api.response.ActivatedJob;
import io.camunda.zeebe.spring.client.annotation.JobWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import java.util.Map;

@Component
public class PitchCancellationWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(PitchCancellationWorker.class);
    @Autowired private DatabaseService dbService;

    @JobWorker(type = "service_check_cancellation_policy")
    public Map<String, Object> checkPolicy(final ActivatedJob job) {
        LOGGER.info("Checking cancellation policy for ID {}", job.getVariablesAsMap().get("bookingId"));
        // Logic: For this example, we always require a refund to test the flow
        return Map.of("is_refund_required", true);
    }

    @JobWorker(type = "service_init_refund")
    public void processRefund(final ActivatedJob job) {
        Object bid = job.getVariablesAsMap().get("bookingId");
        LOGGER.info("--- [Worker] Processing REFUND for Booking ID: {} ---", bid);
        if(bid instanceof Number) dbService.updateStatus(((Number) bid).intValue(), "REFUNDED");
    }

    @JobWorker(type = "service_cancel_no_refund")
    public void cancelWithoutRefund(final ActivatedJob job) {
        Object bid = job.getVariablesAsMap().get("bookingId");
        LOGGER.info("--- [Worker] Cancelling (No Refund) for Booking ID: {} ---", bid);
        if(bid instanceof Number) dbService.updateStatus(((Number) bid).intValue(), "CANCELLED");
    }
}