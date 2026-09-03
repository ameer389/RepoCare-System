package com.repocare.backend.report;

import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ReportIdGenerator {

    public String generate() {
        return "rep_" + UUID.randomUUID();
    }
}
