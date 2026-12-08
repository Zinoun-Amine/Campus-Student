package ma.usms.campus360.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(prefix = "campus360.mail", name = "transport", havingValue = "smtp", matchIfMissing = true)
public class SmtpMailDelivery implements OutboundMailDelivery {
    private final JavaMailSender sender;
    private final String from;

    public SmtpMailDelivery(JavaMailSender sender,
                            @Value("${campus360.mail.from:campus360@usms.ac.ma}") String from) {
        this.sender = sender;
        this.from = from;
    }

    @Override
    public void send(String recipient, String subject, String body) {
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(body);
        sender.send(message);
    }
}
