package com.example.PitchBooking.worker;

import com.example.PitchBooking.service.DatabaseService;
import com.example.PitchBooking.service.MailService;
import io.camunda.zeebe.client.api.response.ActivatedJob;
import io.camunda.zeebe.spring.client.annotation.JobWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import java.util.Map;

@Component
public class PitchVerificationWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(PitchVerificationWorker.class);

    @Autowired private MailService mailService;
    @Autowired private DatabaseService dbService;

    @JobWorker(type = "service_verify_request")
    public Map<String, Object> verify(final ActivatedJob job) {
        LOGGER.info("[TRACE] Worker: service_verify_request");
        LOGGER.info("   -> Job Key: {}", job.getKey());

        Map<String, Object> v = job.getVariablesAsMap();
        String pitchType = (String) v.get("pitchType");

        LOGGER.info("   -> Validating Pitch Type: {}", pitchType);

        boolean approved = pitchType == null || !pitchType.toLowerCase().contains("maintenance");
        LOGGER.info("   -> Decision: {}", approved ? "AUTO-APPROVED" : "AUTO-REJECTED");

        return Map.of("is_accepted", approved, "is_verified", approved);
    }


    @JobWorker(type = "service_notify_rejection")
    public void notifyRejection(final ActivatedJob job) {
        LOGGER.info("[TRACE] Worker: service_notify_rejection");
        String email = (String) job.getVariablesAsMap().get("clientEmail");
        if (email != null) {
            LOGGER.info("   -> Sending Rejection Email to {}", email);
            mailService.sendEmail(email, "Booking Rejected", "Pitch unavailable.");
        } else {
            LOGGER.warn("   -> No email found in variables.");
        }
    }


    @JobWorker(type = "service_set_status_accepted")
    public void setStatusAccepted(final ActivatedJob job) {
        LOGGER.info("[TRACE] Worker: service_set_status_accepted");
        Object bid = job.getVariablesAsMap().get("bookingId");
        if (bid instanceof Number) {
            LOGGER.info("   -> Setting Booking ID {} to ACCEPTED in DB.", bid);
            dbService.updateStatus(((Number) bid).intValue(), "ACCEPTED");
        } else {
            LOGGER.warn("   -> Invalid Booking ID: {}", bid);
        }
    }
}