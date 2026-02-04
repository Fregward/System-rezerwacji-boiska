package com.example.PitchBooking.model;

public class PitchBooking {
    private int id;
    private String clientName;
    private String clientEmail;
    private String pitchType;
    private String date;
    private String startTime; // Added field
    private String endTime;   // Added field
    private String status;
    private double price;

    public PitchBooking() {}

    // OLD Constructor (Keep this if other parts of your code still use it, or remove it)
    public PitchBooking(String clientName, String clientEmail, String pitchType, String date) {
        this.clientName = clientName;
        this.clientEmail = clientEmail;
        this.pitchType = pitchType;
        this.date = date;
        this.status = "PENDING";
    }

    // NEW Constructor (This is the one missing!)
    public PitchBooking(String clientName, String clientEmail, String pitchType, String date, String startTime, String endTime) {
        this.clientName = clientName;
        this.clientEmail = clientEmail;
        this.pitchType = pitchType;
        this.date = date;
        this.startTime = startTime;
        this.endTime = endTime;
        this.status = "PENDING";
    }

    // Getters and Setters
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getClientName() { return clientName; }
    public void setClientName(String name) { this.clientName = name; }

    public String getClientEmail() { return clientEmail; }
    public void setClientEmail(String email) { this.clientEmail = email; }

    public String getPitchType() { return pitchType; }
    public void setPitchType(String type) { this.pitchType = type; }

    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }

    public String getStartTime() { return startTime; }
    public void setStartTime(String startTime) { this.startTime = startTime; }

    public String getEndTime() { return endTime; }
    public void setEndTime(String endTime) { this.endTime = endTime; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = price; }
}