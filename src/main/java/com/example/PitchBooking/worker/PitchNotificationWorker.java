package com.example.PitchBooking.worker;

import com.example.PitchBooking.model.PitchBooking;
import com.example.PitchBooking.service.DatabaseService;
import com.example.PitchBooking.service.MailService;
import io.camunda.zeebe.client.api.response.ActivatedJob;
import io.camunda.zeebe.spring.client.annotation.CustomHeaders;
import io.camunda.zeebe.spring.client.annotation.JobWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import java.util.Map;

@Component
public class PitchNotificationWorker {

    private static final Logger LOGGER = LoggerFactory.getLogger(PitchNotificationWorker.class);
    @Autowired private MailService mailService;
    @Autowired private DatabaseService dbService;

    // Base URL for the frontend task handler
    private static final String TASK_URL = "http://localhost:9090/action.html";

    @JobWorker(type = "service_send_interaction_email")
    public void sendInteractionEmail(final ActivatedJob job, @CustomHeaders Map<String, String> headers) {
        Map<String, Object> vars = job.getVariablesAsMap();
        String type = headers.getOrDefault("email_type", "action");
        String email = (String) vars.get("clientEmail");
        Object bookingId = vars.get("bookingId");
        long pKey = job.getProcessInstanceKey();


        if (email == null && bookingId != null) {
            PitchBooking b = dbService.getBookingById(Integer.parseInt(bookingId.toString()));
            if (b != null) email = b.getClientEmail();
        }

        if (email == null) {
            LOGGER.error("Cannot send email: Recipient unknown for Booking {}", bookingId);
            return;
        }

        LOGGER.info("Sending '{}' email to {}", type, email);

        // Construct the Action Link with context so action.html can find the task
        // We pass both bookingId (if available) and processInstanceKey (pKey)
        String actionLink = TASK_URL + "?pKey=" + pKey;

        String subject;
        String message;

        switch (type.toLowerCase()) {
            case "payment":
                subject = "Action Required: Payment for Booking #" + bookingId;
                message = "Your booking has been tentatively accepted.\n\n" +
                        "Please complete the payment to confirm your slot.\n" +
                        "Click here to proceed: " + actionLink;
                break;

            case "alternatives":
                subject = "Booking Update: Slot Unavailable";
                message = "Unfortunately, the slot you requested is no longer available.\n\n" +
                        "Please check the available alternatives and reschedule.\n" +
                        "Click here to choose a new time: " + actionLink;
                break;

            case "verification":
                subject = "Action Required: Verify Booking Information";
                message = "We require additional information or verification for your booking #" + bookingId + ".\n\n" +
                        "Please provide the necessary details here: " + actionLink;
                break;

            case "confirmation":
                subject = "Booking Confirmed: #" + bookingId;
                message = "Success! Your booking has been fully confirmed.\n\n" +
                        "We look forward to seeing you on the pitch.";
                break;

            case "cancellation":
                subject = "Booking Cancelled: #" + bookingId;
                message = "Your booking has been cancelled as requested (or due to timeout).\n\n" +
                        "If this was a mistake, please make a new booking.";
                break;

            default:
                subject = "Update regarding your booking";
                message = "There is a pending action regarding your booking.\n\n" +
                        "Please check your dashboard: " + actionLink;
                break;
        }

        mailService.sendEmail(email, subject, message);
    }
}