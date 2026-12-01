package com.example.demo.service;

public interface OutboundMailDelivery {
    void send(String recipient, String subject, String body);
}
