package ma.usms.campus360.service;

public interface OutboundMailDelivery {
    void send(String recipient, String subject, String body);
}
