package com.example.PitchBooking.exception;

public class SlotUnavailableException extends PitchBookingException {
    public SlotUnavailableException(String pitchType, String date) {
        super("No availability found for " + pitchType + " on " + date);
    }
}