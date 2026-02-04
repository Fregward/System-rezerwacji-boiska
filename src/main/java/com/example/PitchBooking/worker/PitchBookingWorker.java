package com.example.PitchBooking.worker;

import com.example.PitchBooking.model.PitchBooking;
import com.example.PitchBooking.service.DatabaseService;
import io.camunda.zeebe.client.api.response.ActivatedJob;
import io.camunda.zeebe.spring.client.annotation.JobWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import java.util.Map;

@Component
public class PitchBookingWorker {
    private static final Logger LOGGER = LoggerFactory.getLogger(PitchBookingWorker.class);

    @Autowired private DatabaseService dbService;

    @JobWorker(type = "init_booking")
    public void init(final ActivatedJob job) {
        LOGGER.info("[TRACE] Worker: init_booking");
        LOGGER.info("   -> Job Key: {}", job.getKey());
        LOGGER.info("   -> Process Instance Key: {}", job.getProcessInstanceKey());
        LOGGER.info("   -> Initializing new Booking...");
    }

    @JobWorker(type = "service_check_availability")
    public Map<String, Object> check(final ActivatedJob job) {
        LOGGER.info("[TRACE] Worker: service_check_availability");
        LOGGER.info("   -> Job Key: {}", job.getKey());

        Map<String, Object> v = job.getVariablesAsMap();
        LOGGER.info("   -> Checking: {} on {}", v.get("pitchType"), v.get("requestedDate"));

        PitchBooking b = new PitchBooking(
                (String)v.get("clientName"), (String)v.get("clientEmail"),
                (String)v.get("pitchType"), (String)v.get("requestedDate"),
                (String)v.get("startTime"), (String)v.get("endTime"));
        b.setPrice(100.0);

        Integer id = dbService.attemptReservation(b);

        if (id != null) {
            LOGGER.info("   -> Availability OK. Generated Booking ID: {}", id);
            return Map.of(
                    "is_available", true,
                    "bookingId", id,
                    "amount", b.getPrice()
            );
        } else {
            LOGGER.warn("   -> Availability Failed (Slot taken).");
            return Map.of(
                    "is_available", false,
                    "failure_reason", "Slot Overlap"
            );
        }
    }
    @JobWorker(type = "service_check_availability_rb")
    public Map<String, Object> checkReschedule(final ActivatedJob job) {
        LOGGER.info("[TRACE] Worker: service_check_availability_rb");

        Map<String, Object> vars = job.getVariablesAsMap();


        Integer bookingId = (Integer) vars.get("bookingId");
        String requestedDate = (String) vars.get("requestedDate");
        String startTime = (String) vars.get("startTime");
        String endTime = (String) vars.get("endTime");
        String pitchType = (String) vars.get("pitchType");

        if (bookingId == null || requestedDate == null) {
            LOGGER.error("   -> Missing required variables for reschedule check!");
            return Map.of("is_slot_available", false);
        }

        boolean isAvailable = dbService.checkAndReserveReschedule(
                pitchType,
                requestedDate,
                startTime,
                endTime,
                bookingId
        );

        if (isAvailable) {
            LOGGER.info("   -> Reschedule OK: Slot free for Booking ID {}", bookingId);
        } else {
            LOGGER.warn("   -> Reschedule FAILED: Slot conflict in DB for ID {}", bookingId);
        }

        return Map.of("is_slot_available", isAvailable);
    }

    @JobWorker(type = "service_save_pending")
    public void savePending(final ActivatedJob job) {
        LOGGER.info("[TRACE] Worker: service_save_pending");
        Object id = job.getVariablesAsMap().get("bookingId");
        if (id instanceof Number) {
            dbService.updateStatus(((Number) id).intValue(), "PENDING");
            LOGGER.info("   -> DB Updated: Booking ID {} set to PENDING.", id);
        } else {
            LOGGER.error("   -> Error: Booking ID is missing or invalid: {}", id);
        }
    }
}