package ma.usms.campus360.service;

import ma.usms.campus360.repository.JdbcRepository;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MailServiceTests {
    @Test
    void deliveryFailureKeepsTheMessageQueuedForRetry() {
        JdbcRepository store = mock(JdbcRepository.class);
        OutboundMailDelivery delivery = mock(OutboundMailDelivery.class);
        UUID id = UUID.randomUUID();
        when(store.list(anyString())).thenReturn(List.of(Map.of("id", id,
                "recipient", "test@usms.ma", "subject", "Confirmation", "body", "Inscription confirmée")));
        doThrow(new IllegalStateException("Mail provider unavailable"))
                .when(delivery).send("test@usms.ma", "Confirmation", "Inscription confirmée");

        new MailService(store, delivery).deliver();

        verify(store).update("UPDATE outbound_email SET next_attempt_at = now() + interval '30 seconds' WHERE id = ?", id);
        verify(store, never()).update("DELETE FROM outbound_email WHERE id = ?", id);
    }
}
