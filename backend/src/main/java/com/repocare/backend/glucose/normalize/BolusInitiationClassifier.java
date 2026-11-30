package com.repocare.backend.glucose.normalize;

import com.repocare.backend.glucose.model.BolusInitiation;
import com.repocare.backend.glucose.model.ClassificationEvidence;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Decides who started a bolus from explicit evidence only.
 *
 * <ul>
 *   <li>Evidence matching an automatic marker (default {@code carelink.activationType=AUTOCORRECTION}, verified in
 *       the Nightscout proof of concept) gives AUTOMATIC.</li>
 *   <li>Evidence matching a manual marker gives MANUAL. No manual marker is verified yet, so none is configured.</li>
 *   <li>Both kinds of evidence give UNKNOWN with a conflict flag; no evidence gives UNKNOWN. A missing automatic marker
 *       never means MANUAL.</li>
 * </ul>
 * Field names match exactly; values match ignoring case.
 */
final class BolusInitiationClassifier {

    record Decision(BolusInitiation initiation, boolean conflicting) {
    }

    private final Set<String> automatic;
    private final Set<String> manual;

    BolusInitiationClassifier(List<String> automaticMarkers, List<String> manualMarkers) {
        this.automatic = normalize(automaticMarkers);
        this.manual = normalize(manualMarkers);
    }

    Decision classify(List<ClassificationEvidence> evidence) {
        boolean isAutomatic = evidence.stream().anyMatch(item -> automatic.contains(marker(item)));
        boolean isManual = evidence.stream().anyMatch(item -> manual.contains(marker(item)));
        if (isAutomatic && isManual) {
            return new Decision(BolusInitiation.UNKNOWN, true);
        }
        if (isAutomatic) {
            return new Decision(BolusInitiation.AUTOMATIC, false);
        }
        if (isManual) {
            return new Decision(BolusInitiation.MANUAL, false);
        }
        return new Decision(BolusInitiation.UNKNOWN, false);
    }

    private static String marker(ClassificationEvidence item) {
        return item.field() + "=" + item.value().trim().toUpperCase(Locale.ROOT);
    }

    private static Set<String> normalize(List<String> markers) {
        return markers.stream()
                .map(String::trim)
                .filter(marker -> marker.indexOf('=') > 0)
                .map(marker -> {
                    int split = marker.indexOf('=');
                    return marker.substring(0, split).trim() + "="
                            + marker.substring(split + 1).trim().toUpperCase(Locale.ROOT);
                })
                .collect(Collectors.toUnmodifiableSet());
    }
}
