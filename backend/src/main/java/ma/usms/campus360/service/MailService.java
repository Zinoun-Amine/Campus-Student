package ma.usms.campus360.service;

import ma.usms.campus360.repository.JdbcRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MailService {
    private static final Logger log = LoggerFactory.getLogger(MailService.class);
    private final JdbcRepository store;
    private final OutboundMailDelivery delivery;

    public MailService(JdbcRepository store, OutboundMailDelivery delivery) {
        this.store = store;
        this.delivery = delivery;
    }

    public void enqueue(String recipient, String subject, String body) {
        store.update("INSERT INTO outbound_email(recipient, subject, body) VALUES (?, ?, ?)", recipient, subject, body);
    }

    @Scheduled(fixedDelay=5000)
    @Transactional
    public void deliver() {
        var messages = store.list("SELECT * FROM outbound_email WHERE next_attempt_at <= now() ORDER BY next_attempt_at LIMIT 10 FOR UPDATE SKIP LOCKED");
        for (var row : messages) {
            try {
                delivery.send((String) row.get("recipient"), (String) row.get("subject"), (String) row.get("body"));
                store.update("DELETE FROM outbound_email WHERE id = ?", row.get("id"));
            } catch (RuntimeException exception) {
                store.update("UPDATE outbound_email SET next_attempt_at = now() + interval '30 seconds' WHERE id = ?", row.get("id"));
                log.warn("Email delivery failed for queued message {}. Delivery will be retried.", row.get("id"), exception);
            }
        }
    }
}
