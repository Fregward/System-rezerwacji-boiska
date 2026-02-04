package com.example.PitchBooking.worker;

import com.example.PitchBooking.service.DatabaseService;
import com.example.PitchBooking.service.MailService;
import io.camunda.zeebe.client.ZeebeClient;
import io.camunda.zeebe.client.api.response.ActivatedJob;
import io.camunda.zeebe.spring.client.annotation.JobWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.Random;

@Component
public class PitchPaymentWorker {
    private static final Logger LOGGER = LoggerFactory.getLogger(PitchPaymentWorker.class);

    @Autowired private MailService mailService;
    @Autowired private DatabaseService dbService;
    @Autowired private ZeebeClient zeebeClient;

    private Integer safeInt(Object o) { return (o instanceof Number) ? ((Number) o).intValue() : null; }

    @JobWorker(type = "service_init_payment")
    public Map<String, Object> initPayment(final ActivatedJob job) {
        Map<String, Object> v = job.getVariablesAsMap();
        Integer id = safeInt(v.get("bookingId"));

        LOGGER.info("Initiating payment for Booking ID {}", id);

        boolean success = new Random().nextInt(10) > 0; // 90% success

        if (success) {
            LOGGER.info("Payment SUCCESS for Booking ID {}", id);
        } else {
            LOGGER.warn("Payment FAILED for Booking ID {}", id);
        }

        return Map.of("is_payment_successful", success);
    }

    @JobWorker(type = "service_handle_failed_payment")
    public Map<String, Object> fail(final ActivatedJob job) {
        Map<String, Object> vars = job.getVariablesAsMap();
        int r = safeInt(vars.getOrDefault("retry_count", 0));
        Integer id = safeInt(vars.get("bookingId"));

        LOGGER.warn("Handling failed payment for ID {}. Retry Count: {}", id, r);

        if (r >= 3 && id != null) {
            LOGGER.error("Max retries reached for ID {}. Cancelling booking to release slot.", id);
            dbService.cancelBooking(id);
        }

        return Map.of("retry_count", r + 1);
    }

    @JobWorker(type = "service_send_confirmation")
    public void confirm(final ActivatedJob job) {
        Map<String, Object> vars = job.getVariablesAsMap();
        String e = (String) vars.get("clientEmail");
        Object bookingId = vars.get("bookingId");

        if (e == null && bookingId != null) {
            com.example.PitchBooking.model.PitchBooking b =
                    dbService.getBookingById(Integer.parseInt(bookingId.toString()));
            if (b != null) e = b.getClientEmail();
        }

        LOGGER.info("Sending payment confirmation email to {}", e);
        if (e != null) {
            mailService.sendEmail(e, "Confirmed", "Payment Received.");
        } else {
            LOGGER.error("Failed to send confirmation: No email found for Booking ID {}", bookingId);
        }
    }

    @JobWorker(type = "msg_payment_complete")
    public void notifyRescheduling(final ActivatedJob job) {
        Map<String, Object> variables = job.getVariablesAsMap();

        // Retrieve the key of the Rescheduling process, NOT the payment process
        Object parentKey = variables.get("parentProcessInstanceKey");

        if (parentKey != null) {
            LOGGER.info("Broadcasting PaymentProcessed message for Parent Instance Key: {}", parentKey);

            zeebeClient.newPublishMessageCommand()
                    .messageName("PaymentProcessed")
                    .correlationKey(String.valueOf(parentKey))
                    .timeToLive(java.time.Duration.ofMinutes(10))
                    .variables(variables)
                    .send().join();
        } else {
            LOGGER.warn("No parentProcessInstanceKey found. Rescheduling process will not be notified.");
        }
    }
}