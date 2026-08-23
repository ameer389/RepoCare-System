package com.repocare.backend.alert.dto;

import java.util.List;

public record GetAlertsResponse(
        List<AlertResponse> alerts
) {
}
