package com.repocare.backend.hardware.pubsub;

import com.repocare.backend.hardware.events.SensorEvent;

public interface SensorEventConsumer {
    void consume(SensorEvent event);
}
