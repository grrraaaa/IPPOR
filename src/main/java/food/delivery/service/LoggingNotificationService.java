package food.delivery.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LoggingNotificationService implements NotificationService {

    private static final Logger LOG = LoggerFactory.getLogger(LoggingNotificationService.class);

    @Override
    public void sendNotification(String message) {
        LOG.info("Notification sent: {}", message);
    }
}
