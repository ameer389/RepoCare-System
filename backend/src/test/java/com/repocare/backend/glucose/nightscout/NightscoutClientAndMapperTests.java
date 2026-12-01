package com.repocare.backend.glucose.nightscout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.nightscout.NightscoutException.Kind;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** The API client against scripted responses, and the document mapping. Synthetic documents only. */
class NightscoutClientAndMapperTests {

    private static final NightscoutSite SITE = new NightscoutSite("site.nightscoutpro.com");
    private final ObjectMapper json = new ObjectMapper();

    private NightscoutClient client(int status, String body, Long retryAfter, List<String> paths) {
        return new NightscoutClient((site, path, bearer) -> {
            paths.add(path + "|" + bearer);
            return new NightscoutTransport.Response(status, body.getBytes(StandardCharsets.UTF_8), retryAfter);
        }, json);
    }

    private Kind kind(Runnable call) {
        try {
            call.run();
            return null;
        } catch (NightscoutException failure) {
            return failure.kind();
        }
    }

    @Nested
    class Client {

        @Test
        void exchangesTheKeyForAJwtAndSendsItAsBearer() {
            List<String> paths = new java.util.ArrayList<>();
            NightscoutClient ok = client(200, "{\"token\":\"aaa.bbb.ccc\"}", null, paths);

            assertThat(ok.exchangeToken(SITE, "repocare-0123456789")).isEqualTo("aaa.bbb.ccc");
            assertThat(paths).containsExactly("/api/v2/authorization/request/repocare-0123456789|null");

            List<String> history = new java.util.ArrayList<>();
            client(200, "{\"status\":200,\"result\":[]}", null, history).history(SITE, "aaa.bbb.ccc",
                    NightscoutClient.ENTRIES, 1700000000000L, 500);
            assertThat(history).containsExactly("/api/v3/entries/history/1700000000000?limit=500|aaa.bbb.ccc");
        }

        @Test
        void malformedKeysNeverReachNightscout() {
            List<String> paths = new java.util.ArrayList<>();
            NightscoutClient client = client(200, "{}", null, paths);
            for (String key : new String[] {"short", "has space-0000", "../../admin", "key?x=1", "a".repeat(181)}) {
                assertThat(kind(() -> client.exchangeToken(SITE, key))).as(key).isEqualTo(Kind.INVALID_ACCESS_KEY);
            }
            assertThat(paths).isEmpty();
        }

        @Test
        void upstreamStatusesMapToStableCodesWithoutFollowingRedirects() {
            List<String> paths = new java.util.ArrayList<>();
            assertThat(kind(() -> client(401, "", null, paths).exchangeToken(SITE, "repocare-0123456789")))
                    .isEqualTo(Kind.ACCESS_KEY_REJECTED);
            assertThat(kind(() -> client(403, "", null, paths).history(SITE, "a.b.c", "entries", 0, 10)))
                    .isEqualTo(Kind.ACCESS_KEY_REJECTED);
            assertThat(kind(() -> client(302, "", null, paths).exchangeToken(SITE, "repocare-0123456789")))
                    .isEqualTo(Kind.UPSTREAM_UNAVAILABLE);
            assertThat(kind(() -> client(500, "", null, paths).history(SITE, "a.b.c", "entries", 0, 10)))
                    .isEqualTo(Kind.UPSTREAM_UNAVAILABLE);
            assertThat(kind(() -> client(200, "<html>", null, paths).history(SITE, "a.b.c", "entries", 0, 10)))
                    .isEqualTo(Kind.UPSTREAM_UNAVAILABLE);
            assertThat(kind(() -> client(200, "{\"token\":\"not-a-jwt\"}", null, paths)
                    .exchangeToken(SITE, "repocare-0123456789"))).isEqualTo(Kind.UPSTREAM_UNAVAILABLE);
            assertThat(kind(() -> client(404, "", null, paths).checkApi(SITE))).isEqualTo(Kind.UNSUPPORTED_SERVER);
            assertThatThrownBy(() -> client(429, "", 30L, paths).history(SITE, "a.b.c", "entries", 0, 10))
                    .isInstanceOfSatisfying(NightscoutException.class, failure -> {
                        assertThat(failure.kind()).isEqualTo(Kind.RATE_LIMITED);
                        assertThat(failure.retryAfter()).isEqualTo(Duration.ofSeconds(30));
                    });
            // A transport failure (DNS policy, TLS, network) is an upstream failure; nothing secret in the message.
            NightscoutClient broken = new NightscoutClient((site, path, bearer) -> {
                throw new NightscoutTransport.TransportFailure("HOST_NOT_ALLOWED_OR_UNRESOLVED");
            }, json);
            assertThatThrownBy(() -> broken.exchangeToken(SITE, "repocare-0123456789"))
                    .isInstanceOf(NightscoutException.class)
                    .hasMessageNotContaining("repocare-0123456789");
        }

        @Test
        void aPageLargerThanRequestedIsRefused() {
            String body = "{\"status\":200,\"result\":[{},{},{}]}";
            assertThat(kind(() -> client(200, body, null, new java.util.ArrayList<>())
                    .history(SITE, "a.b.c", "entries", 0, 2))).isEqualTo(Kind.UPSTREAM_UNAVAILABLE);
        }
    }

    @Nested
    class Mapping {

        private JsonNode doc(String text) throws Exception {
            return json.readTree(text);
        }

        @Test
        void entriesMapSgvAndMeterReadingsAndCountEverythingElse() throws Exception {
            NightscoutMapper.Entries mapped = NightscoutMapper.entries(List.of(
                    doc("{\"identifier\":\"a\",\"type\":\"sgv\",\"sgv\":128,\"date\":1764583200000,"
                            + "\"dateString\":\"2025-12-01T10:00:00.000Z\",\"direction\":\"FortyFiveUp\","
                            + "\"srvModified\":1764583260000,\"device\":\"synthetic\"}"),
                    doc("{\"_id\":\"b\",\"type\":\"mbg\",\"mbg\":\"143\",\"date\":1764583300000}"),
                    doc("{\"identifier\":\"c\",\"type\":\"cal\",\"slope\":1}"),
                    doc("{\"identifier\":\"d\",\"type\":\"sgv\",\"sgv\":120,\"date\":1764583400000,"
                            + "\"isValid\":false,\"srvModified\":1764583500000}")));

            assertThat(mapped.unsupported()).isEqualTo(1);
            assertThat(mapped.deleted()).isEqualTo(1);
            RawGlucoseRecord sgv = mapped.records().get(0);
            assertThat(sgv.sourceRecordId()).isEqualTo("a");
            assertThat(sgv.value()).isEqualTo(128.0);
            assertThat(sgv.unit()).isEqualTo("mg/dL");
            assertThat(sgv.timestamp().epochMillis()).isEqualTo(1764583200000L);
            assertThat(sgv.timestamp().text()).isEqualTo("2025-12-01T10:00:00.000Z");
            assertThat(sgv.sourceModifiedAt()).isEqualTo(Instant.ofEpochMilli(1764583260000L));
            assertThat(sgv.direction()).isEqualTo("FortyFiveUp");
            assertThat(sgv.measurementType()).isEqualTo(MeasurementType.CGM);
            assertThat(sgv.provenance().deviceDisplayName()).isEqualTo("synthetic");
            RawGlucoseRecord meter = mapped.records().get(1);
            assertThat(meter.sourceRecordId()).isEqualTo("b");                 // falls back to _id
            assertThat(meter.value()).isEqualTo(143.0);
            assertThat(meter.measurementType()).isEqualTo(MeasurementType.METER);
            assertThat(meter.sourceModifiedAt()).isNull();                     // legacy document: no srvModified
            assertThat(mapped.records().get(2).deletedAtSource()).isTrue();
        }

        @Test
        void treatmentsKeepOnlySupportedAmountsAndCopyEvidenceWithoutDeciding() throws Exception {
            NightscoutMapper.Treatments mapped = NightscoutMapper.treatments(List.of(
                    doc("{\"identifier\":\"m\",\"eventType\":\"Meal Bolus\",\"carbs\":45,\"insulin\":4.5,"
                            + "\"programmed\":5,\"created_at\":\"2025-12-01T07:30:00Z\"}"),
                    doc("{\"identifier\":\"c\",\"eventType\":\"Correction Bolus\",\"insulin\":0.4,"
                            + "\"created_at\":\"2025-12-01T08:00:00Z\",\"carelink\":{\"activationType\":"
                            + "\"AUTOCORRECTION\",\"bolusType\":\"FAST\",\"type\":\"INSULIN\"}}"),
                    doc("{\"identifier\":\"k\",\"eventType\":\"Carb Correction\",\"carbs\":0,"
                            + "\"created_at\":\"2025-12-01T09:00:00Z\"}"),
                    doc("{\"identifier\":\"s\",\"eventType\":\"Snack Bolus\",\"carbs\":20,"
                            + "\"created_at\":\"2025-12-01T09:30:00Z\"}"),
                    doc("{\"identifier\":\"t\",\"eventType\":\"Temp Basal\",\"rate\":1.5,\"duration\":30,"
                            + "\"created_at\":\"2025-12-01T10:00:00Z\"}"),
                    doc("{\"identifier\":\"n\",\"eventType\":\"Site Change\",\"created_at\":\"2025-12-01T11:00:00Z\"}"),
                    doc("{\"identifier\":\"u\",\"insulin\":1.0,\"created_at\":\"2025-12-01T12:00:00Z\"}")));

            assertThat(mapped.unsupported()).isEqualTo(2);                     // temp basal, site change
            List<RawTreatmentRecord> records = mapped.records();
            RawTreatmentRecord meal = records.get(0);
            assertThat(meal.type()).isEqualTo(TreatmentType.MEAL_BOLUS);
            assertThat(meal.carbsGrams()).isEqualTo(45.0);
            assertThat(meal.insulinUnits()).isEqualTo(4.5);
            assertThat(meal.insulinMeasure()).isEqualTo(InsulinMeasure.DELIVERED);
            assertThat(meal.programmedInsulinUnits()).isEqualTo(5.0);
            RawTreatmentRecord correction = records.get(1);
            assertThat(correction.insulinMeasure()).isEqualTo(InsulinMeasure.UNSPECIFIED);
            assertThat(correction.initiationEvidence()).extracting(Object::toString).containsExactly(
                    "carelink.activationType=AUTOCORRECTION", "carelink.bolusType=FAST", "carelink.type=INSULIN");
            assertThat(records.get(2).carbsGrams()).isZero();                  // zero stays zero
            assertThat(records.get(2).insulinUnits()).isNull();                // missing stays missing
            assertThat(records.get(3).type()).isEqualTo(TreatmentType.CARBOHYDRATE);   // bolus label, no insulin
            assertThat(records.get(4).type()).isEqualTo(TreatmentType.BOLUS);  // no label, typed by amount
            assertThat(records).noneMatch(record -> "Temp Basal".equals(record.sourceEventType()));
        }

        @Test
        void serverModificationFallsBackToTheRecordTimeForLegacyDocuments() throws Exception {
            assertThat(NightscoutMapper.serverModified(doc("{\"srvModified\":5,\"date\":9}"), "entries")).isEqualTo(5L);
            assertThat(NightscoutMapper.serverModified(doc("{\"date\":9}"), "entries")).isEqualTo(9L);
            assertThat(NightscoutMapper.serverModified(doc("{\"created_at\":\"1970-01-01T00:00:01Z\"}"),
                    "treatments")).isEqualTo(1000L);
            assertThat(NightscoutMapper.serverModified(doc("{}"), "treatments")).isNull();
        }
    }
}
