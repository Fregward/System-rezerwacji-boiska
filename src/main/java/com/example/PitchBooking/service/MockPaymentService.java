package com.example.PitchBooking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import java.util.Random;

@Service
public class MockPaymentService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MockPaymentService.class);
    private final Random random = new Random();

    public boolean processPayment(String clientEmail, double amount) {
        LOGGER.info("Attempting to charge {} amount: {}", clientEmail, amount);

        // Mock logic: 90% success rate
        boolean success = random.nextDouble() > 0.1;

        if (success) {
            LOGGER.info("Payment successful.");
        } else {
            LOGGER.warn("Payment failed (Mock rejection).");
        }
        return success;
    }
}