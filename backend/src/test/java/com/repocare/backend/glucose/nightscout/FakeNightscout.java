package com.repocare.backend.glucose.nightscout;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A synthetic Nightscout site behind {@link NightscoutTransport}, implementing the documented API v3 semantics the
 * integration relies on: the v2 token exchange, {@code /version}, {@code /status} permissions, and
 * {@code /{collection}/history/{lastModified}} returning documents with {@code srvModified} STRICTLY greater than the
 * cursor, ordered by it, at most {@code limit}, including soft-deleted ones ({@code isValid = false}).
 * No real person's data.
 */
final class FakeNightscout implements NightscoutTransport {

    static final String KEY = "repocare-0123456789abcdef";

    private final ObjectMapper json = new ObjectMapper();
    final Map<String, String> permissions = new LinkedHashMap<>(Map.of("entries", "r", "treatments", "r",
            "devicestatus", "r", "profile", "r"));
    final Map<String, List<ObjectNode>> collections = new HashMap<>(Map.of(NightscoutClient.ENTRIES, new ArrayList<>(),
            NightscoutClient.TREATMENTS, new ArrayList<>()));
    final List<String> requests = new ArrayList<>();
    String apiVersion = "3.0.4";
    String validKey = KEY;
    boolean keyRevoked;
    /** Forced status for the next requests whose path starts with the key (e.g. "/api/v3/entries/history"). */
    final Map<String, Integer> forcedStatus = new HashMap<>();
    Long retryAfterSeconds;
    /** Runs before each history response (to interfere mid-sync). */
    Consumer<String> beforeHistory = path -> { };
    private int jwtCounter;
    private final Map<String, String> jwts = new HashMap<>();

    @Override
    public Response get(NightscoutSite site, String pathAndQuery, String bearer) {
        requests.add(pathAndQuery);
        for (Map.Entry<String, Integer> forced : forcedStatus.entrySet()) {
            if (pathAndQuery.startsWith(forced.getKey())) {
                return new Response(forced.getValue(), new byte[0], retryAfterSeconds);
            }
        }
        if (pathAndQuery.equals("/api/v3/version")) {
            return ok(json.createObjectNode().put("status", 200).set("result",
                    json.createObjectNode().put("apiVersion", apiVersion)));
        }
        if (pathAndQuery.startsWith("/api/v2/authorization/request/")) {
            String key = pathAndQuery.substring("/api/v2/authorization/request/".length());
            if (!key.equals(validKey) || keyRevoked) {
                return new Response(401, new byte[0], null);
            }
            String jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0In0.sig" + (++jwtCounter);
            jwts.put(jwt, key);
            return ok(json.createObjectNode().put("token", jwt));
        }
        if (bearer == null || !jwts.containsKey(bearer) || keyRevoked) {
            return new Response(401, new byte[0], null);
        }
        if (pathAndQuery.equals("/api/v3/status")) {
            ObjectNode perms = json.createObjectNode();
            permissions.forEach(perms::put);
            return ok(json.createObjectNode().put("status", 200).set("result",
                    json.createObjectNode().set("apiPermissions", perms)));
        }
        for (String collection : collections.keySet()) {
            String prefix = "/api/v3/" + collection + "/history/";
            if (pathAndQuery.startsWith(prefix)) {
                beforeHistory.accept(pathAndQuery);
                String rest = pathAndQuery.substring(prefix.length());
                long lastModified = Long.parseLong(rest.substring(0, rest.indexOf('?')));
                int limit = Integer.parseInt(rest.substring(rest.indexOf("limit=") + "limit=".length()));
                ArrayNode result = json.createArrayNode();
                collections.get(collection).stream()
                        .filter(doc -> doc.path("srvModified").asLong() > lastModified)
                        .sorted(Comparator.comparingLong(doc -> doc.path("srvModified").asLong()))
                        .limit(limit)
                        .forEach(doc -> result.add(doc.deepCopy()));
                return ok(json.createObjectNode().put("status", 200).set("result", result));
            }
        }
        return new Response(404, new byte[0], null);
    }

    private Response ok(ObjectNode body) {
        return new Response(200, body.toString().getBytes(StandardCharsets.UTF_8), null);
    }

    // ---- synthetic data -------------------------------------------------------------------------------------------

    ObjectNode entry(String id, Instant at, double sgv, long srvModified) {
        ObjectNode doc = json.createObjectNode();
        doc.put("identifier", id).put("type", "sgv").put("sgv", sgv).put("date", at.toEpochMilli())
                .put("dateString", at.toString()).put("direction", "Flat").put("device", "synthetic-cgm")
                .put("srvModified", srvModified).put("srvCreated", srvModified);
        collections.get(NightscoutClient.ENTRIES).add(doc);
        return doc;
    }

    ObjectNode treatment(String id, Instant at, String eventType, Double carbs, Double insulin, long srvModified) {
        ObjectNode doc = json.createObjectNode();
        doc.put("identifier", id).put("eventType", eventType).put("date", at.toEpochMilli())
                .put("created_at", at.toString()).put("srvModified", srvModified).put("srvCreated", srvModified);
        if (carbs != null) {
            doc.put("carbs", carbs);
        }
        if (insulin != null) {
            doc.put("insulin", insulin);
        }
        collections.get(NightscoutClient.TREATMENTS).add(doc);
        return doc;
    }

    ObjectNode find(String collection, String id) {
        return collections.get(collection).stream().filter(doc -> id.equals(doc.path("identifier").asText()))
                .findFirst().orElseThrow();
    }

    /** A revision: changes the document and its server modification time (as Nightscout PATCH does). */
    void modify(String collection, String id, long srvModified, Consumer<ObjectNode> change) {
        ObjectNode doc = find(collection, id);
        change.accept(doc);
        doc.put("srvModified", srvModified);
    }

    /** A soft delete (Nightscout API v3 DELETE): the document stays, marked invalid. */
    void softDelete(String collection, String id, long srvModified) {
        modify(collection, id, srvModified, doc -> doc.put("isValid", false));
    }

    long historyRequests(String collection) {
        return requests.stream().filter(path -> path.startsWith("/api/v3/" + collection + "/history/")).count();
    }
}
