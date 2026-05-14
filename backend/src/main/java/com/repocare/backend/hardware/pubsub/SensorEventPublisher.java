package com.repocare.backend.hardware.pubsub;

import com.repocare.backend.hardware.events.SensorEvent;

public interface SensorEventPublisher {
    void publish(SensorEvent event);
}
