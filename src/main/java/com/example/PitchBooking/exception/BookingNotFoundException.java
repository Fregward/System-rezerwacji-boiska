package com.example.PitchBooking.exception;

public class BookingNotFoundException extends PitchBookingException {
    public BookingNotFoundException(long bookingId) {
        super("Booking with ID " + bookingId + " not found.");
    }
}