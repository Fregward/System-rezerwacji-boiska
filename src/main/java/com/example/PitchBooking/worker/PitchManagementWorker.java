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
import java.util.List;

@Component
public class PitchManagementWorker {
    private static final Logger LOGGER = LoggerFactory.getLogger(PitchManagementWorker.class);

    @Autowired private ZeebeClient zeebeClient;
    @Autowired private MailService mailService;
    @Autowired private DatabaseService dbService;

    private Integer safeInt(Object o) { return (o instanceof Number) ? ((Number) o).intValue() : null; }


    @JobWorker(type = "service_save_changes")
    public Map<String, Object> saveCalendarChanges(final ActivatedJob job) {
        Map<String, Object> v = job.getVariablesAsMap();
        String pitchType = (String) v.get("pitchType");
        String blockDate = (String) v.get("blockDate");
        String reason = (String) v.getOrDefault("reason", "Maintenance");

        LOGGER.info("--- [Worker] Saving Availability Block: {} on {} ({}) ---", pitchType, blockDate, reason);

        if (pitchType != null && blockDate != null) {
            dbService.addAvailabilityBlock(pitchType, blockDate, reason);
        }

        List<Map<String, Object>> conflicts = dbService.findConflictingBookings(pitchType, blockDate);
        boolean affectsBookings = !conflicts.isEmpty();

        LOGGER.info("Changes saved. Affects {} bookings.", conflicts.size());

        return Map.of("affects_bookings", affectsBookings);
    }

    @JobWorker(type = "service_list_affected")
    public Map<String, Object> listAffectedBookings(final ActivatedJob job) {
        Map<String, Object> v = job.getVariablesAsMap();
        String pitchType = (String) v.get("pitchType");
        String blockDate = (String) v.get("blockDate");

        LOGGER.info("--- [Worker] Listing affected bookings for: {} on {} ---", pitchType, blockDate);


        List<Map<String, Object>> affected = dbService.findConflictingBookings(pitchType, blockDate);
        int count = affected.size();


        boolean actionRequired = count > 0;

        return Map.of(
                "admin_action_required", actionRequired,
                "affected_count", count,
                "affected_list", affected
        );
    }

    @JobWorker(type = "msg_trigger_payment")
    public Map<String, Object> triggerPayment(final ActivatedJob job) {
        Map<String, Object> vars = job.getVariablesAsMap();

        long piKey = job.getProcessInstanceKey();
        vars.put("parentProcessInstanceKey", piKey);

        Object bid = vars.get("bookingId");
        LOGGER.info("Triggering Payment Process for Booking ID: {}", bid);

        zeebeClient.newPublishMessageCommand()
                .messageName("BookingAccepted")
                .correlationKey(String.valueOf(bid))
                .variables(vars)
                .send().join();



        return Map.of("processInstanceKey", piKey);
    }

    @JobWorker(type = "service_check_availability_rb")
    public Map<String, Object> checkReschedule(final ActivatedJob job) {
        Map<String, Object> v = job.getVariablesAsMap();
        LOGGER.info("Checking reschedule availability for ID {}", v.get("bookingId"));

        boolean avail = dbService.checkAndReserveReschedule(
                (String)v.get("pitchType"), (String)v.get("requestedDate"),
                (String)v.get("startTime"), (String)v.get("endTime"), safeInt(v.get("bookingId")));

        LOGGER.info("Reschedule Availability Result for ID {}: {}", v.get("bookingId"), avail);
        return Map.of("is_slot_available", avail);
    }

    @JobWorker(type = "service_calc_price_diff")
    public Map<String, Object> calcDiff(final ActivatedJob job) {
        LOGGER.debug("Calculating price difference for ID {}", job.getVariablesAsMap().get("bookingId"));
        return Map.of("is_surcharge_required", true, "surcharge_amount", 20.0);
    }

    @JobWorker(type = "service_update_booking")
    public void updateBooking(final ActivatedJob job) {
        Map<String, Object> v = job.getVariablesAsMap();
        Integer id = safeInt(v.get("bookingId"));
        if (id != null) {
            LOGGER.info("Finalizing reschedule (confirming status) for ID {}", id);
            dbService.confirmReschedule(id);
        } else {
            LOGGER.error("Failed to update booking: Booking ID is null");
        }
    }

    @JobWorker(type = "service_notify_clients")
    public void notifyClients(final ActivatedJob job) {
        Map<String, Object> v = job.getVariablesAsMap();

        if (v.containsKey("blockDate")) {
            List<Map<String, Object>> list = dbService.findConflictingBookings((String)v.get("pitchType"), (String)v.get("blockDate"));
            LOGGER.info("Processing {} bookings affected by block on {}", list.size(), v.get("blockDate"));

            for(Map<String, Object> b : list) {
                String email = (String)b.get("client_email");
                String bookingId = String.valueOf(b.get("id"));

                LOGGER.info("Notifying client {} (ID: {}) and triggering reschedule process.", email, bookingId);
                mailService.sendEmail(email, "Reschedule Required", "Pitch unavailable. Starting reschedule process.");

                zeebeClient.newPublishMessageCommand()
                        .messageName("AvailabilityChanged")
                        .correlationKey(bookingId)
                        .variables(Map.of("bookingId", bookingId, "clientEmail", email))
                        .send().join();
            }
            dbService.cancelBookingsForDate((String)v.get("pitchType"), (String)v.get("blockDate"));
        } else {
            LOGGER.info("Sending simple rejection email to {}", v.get("clientEmail"));
            mailService.sendEmail((String)v.get("clientEmail"), "Slot Unavailable", "Please choose a new date.");
        }
    }
}