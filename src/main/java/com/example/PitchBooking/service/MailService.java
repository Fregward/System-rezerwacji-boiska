package com.example.PitchBooking.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class MailService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MailService.class);

    @Autowired
    private JavaMailSender emailSender;

    @Value("${spring.mail.username}")
    private String fromEmail;

    public void sendEmail(String to, String subject, String text) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail); // Matches the app.properties username
            message.setTo(to);
            message.setSubject(subject);
            message.setText(text);

            emailSender.send(message);
            LOGGER.info("Email SENT to: {} | Subject: {}", to, subject);
        } catch (Exception e) {
            LOGGER.error("Failed to send email to {}", to, e);

        }
    }
}