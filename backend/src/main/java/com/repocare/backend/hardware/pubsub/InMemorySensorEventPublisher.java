package com.repocare.backend.hardware.pubsub;

import com.repocare.backend.hardware.events.SensorEvent;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class InMemorySensorEventPublisher implements SensorEventPublisher {
    private final List<SensorEventConsumer> consumers;

    public InMemorySensorEventPublisher(List<SensorEventConsumer> consumers) {
        this.consumers = consumers;
    }

    @Override
    public void publish(SensorEvent event) {
        consumers.forEach(consumer -> consumer.consume(event));
    }
}
