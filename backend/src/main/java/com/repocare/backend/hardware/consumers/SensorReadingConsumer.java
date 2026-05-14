package com.repocare.backend.hardware.consumers;

import com.repocare.backend.hardware.events.SensorEvent;
import com.repocare.backend.hardware.pubsub.SensorEventConsumer;
import org.springframework.stereotype.Component;

@Component
public class SensorReadingConsumer implements SensorEventConsumer {
    @Override
    public void consume(SensorEvent event) {
        // Placeholder for asynchronous sensor ingestion workflows only.
    }
}
