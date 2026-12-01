package ua.shelter.api;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ua.shelter.model.Animal;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduleApiTest extends ApiTestSupport {

    private static final String BOB_2020 = "CHIP001|2020-01-10";
    private static final String REX_2021 = "CHIP002|2021-03-01";
    private static final String MISTY_2022 = "CHIP003|2022-05-15";
    private static final String BOB_2023 = "CHIP001|2023-01-20";

    private void addSample() {
        Animal bob = newAnimal("CHIP001", "Bob", "2016-05-23", "HEALTHY");
        Animal rex = newAnimal("CHIP002", "Rex", "2019-02-14", "UNDER_TREATMENT");
        Animal misty = newAnimal("CHIP003", "Misty", "2021-07-01", "HEALTHY");
        schedules.add(newSchedule(bob, IVAN, "2020-01-10", null, 3));
        schedules.add(newSchedule(rex, IVAN, "2021-03-01", "2024-03-01", 2));
        schedules.add(newSchedule(misty, OLENA, "2022-05-15", null, 4));
        schedules.add(newSchedule(bob, OLENA, "2023-01-20", "2023-12-31", 5));
    }

    private static List<String> ids(JsonNode array) {
        List<String> result = new ArrayList<>();
        array.forEach(node -> result.add(
                node.get("animal").get("chipNumber").asText() + "|" + node.get("startDate").asText()));
        return result;
    }

    @Test
    @DisplayName("GET collection: 200, array of expected length, JSON content type with UTF-8")
    void getCollectionReturnsArray() throws Exception {
        addSample();

        HttpResponse<String> response = get("/api/schedules");

        assertEquals(200, response.statusCode());
        String contentType = response.headers().firstValue("Content-Type").orElseThrow().toLowerCase();
        assertTrue(contentType.contains("application/json"));
        assertTrue(contentType.contains("charset=utf-8"));
        JsonNode body = tree(response);
        assertTrue(body.isArray());
        assertEquals(4, body.size());
    }

    @Test
    @DisplayName("GET by identity with an encoded pipe: 200 for an existing schedule")
    void getExistingSchedule() throws Exception {
        addSample();

        HttpResponse<String> response = get("/api/schedules/CHIP002%7C2021-03-01");

        assertEquals(200, response.statusCode());
        JsonNode body = tree(response);
        assertEquals(2, body.get("feedingsPerDay").asInt());
        assertEquals("2024-03-01", body.get("endDate").asText());
        assertEquals("CHIP002", body.get("animal").get("chipNumber").asText());
    }

    @Test
    @DisplayName("GET by identity: 404 with an ApiError body for a missing schedule")
    void getMissingScheduleReturnsApiError() throws Exception {
        HttpResponse<String> response = get("/api/schedules/CHIP999%7C2020-01-10");

        assertEquals(404, response.statusCode());
        ApiError error = error(response);
        assertEquals(404, error.status());
        assertEquals("Not Found", error.error());
        assertTrue(error.violations().isEmpty());
    }

    @Test
    @DisplayName("POST valid schedule: 201, encoded Location, and GET by Location returns the same object")
    void postCreatesSchedule() throws Exception {
        HttpResponse<String> created = post("/api/schedules", scheduleJson("CHIP001", "2024-05-01", null, 3));

        assertEquals(201, created.statusCode());
        assertEquals("/api/schedules/CHIP001%7C2024-05-01", location(created));
        HttpResponse<String> fetched = get(location(created));
        assertEquals(200, fetched.statusCode());
        assertEquals(tree(created), tree(fetched));
        assertEquals(1, schedules.size());
    }

    @Test
    @DisplayName("POST schedule breaking the custom annotation: 400 with all violations, repository unchanged")
    void postBreakingCustomAnnotationReportsAllViolations() throws Exception {
        HttpResponse<String> response = post("/api/schedules",
                scheduleJson("CHIP001", "2010-01-01", "2009-01-01", 9));

        assertEquals(400, response.statusCode());
        ApiError error = error(response);
        Set<String> fields = error.violations().stream()
                .map(ApiError.Violation::field)
                .collect(Collectors.toSet());
        assertEquals(4, error.violations().size());
        assertEquals(Set.of("feedingsPerDay", "endDate", "startDate"), fields);
        assertEquals(0, schedules.size());
    }

    @Test
    @DisplayName("POST schedule with end date before start date: single violation on endDate")
    void postEndBeforeStartReportsEndDate() throws Exception {
        HttpResponse<String> response = post("/api/schedules",
                scheduleJson("CHIP001", "2024-05-01", "2024-01-01", 3));

        assertEquals(400, response.statusCode());
        Set<String> fields = error(response).violations().stream()
                .map(ApiError.Violation::field)
                .collect(Collectors.toSet());
        assertEquals(Set.of("endDate"), fields);
        assertEquals(0, schedules.size());
    }

    @Test
    @DisplayName("POST duplicate schedule: 409 and the repository size is unchanged")
    void postDuplicateReturnsConflict() throws Exception {
        addSample();

        HttpResponse<String> response = post("/api/schedules", scheduleJson("CHIP001", "2020-01-10", null, 6));

        assertEquals(409, response.statusCode());
        assertEquals("Conflict", error(response).error());
        assertEquals(4, schedules.size());
        assertEquals(3, schedules.findByIdentity(BOB_2020).orElseThrow().getFeedingsPerDay());
    }

    @Test
    @DisplayName("POST broken JSON: 400, wrong Content-Type: 415")
    void postBrokenJsonAndWrongContentType() throws Exception {
        HttpResponse<String> broken = post("/api/schedules", "{ \"animal\": ");
        HttpResponse<String> wrongType = send("POST", "/api/schedules", "application/xml", "<schedule/>");

        assertEquals(400, broken.statusCode());
        assertEquals(415, wrongType.statusCode());
        assertEquals("Unsupported Media Type", error(wrongType).error());
        assertEquals(0, schedules.size());
    }

    @Test
    @DisplayName("PUT existing schedule: 200 and the change is visible in GET")
    void putUpdatesSchedule() throws Exception {
        addSample();

        HttpResponse<String> response = put("/api/schedules/CHIP001%7C2020-01-10",
                scheduleJson("CHIP001", "2020-01-10", "2025-01-01", 5));

        assertEquals(200, response.statusCode());
        JsonNode fetched = tree(get("/api/schedules/CHIP001%7C2020-01-10"));
        assertEquals(5, fetched.get("feedingsPerDay").asInt());
        assertEquals("2025-01-01", fetched.get("endDate").asText());
        assertEquals(5, schedules.findByIdentity(BOB_2020).orElseThrow().getFeedingsPerDay());
    }

    @Test
    @DisplayName("PUT missing schedule: 404")
    void putMissingScheduleReturnsNotFound() throws Exception {
        HttpResponse<String> response = put("/api/schedules/CHIP001%7C2030-01-01",
                scheduleJson("CHIP001", "2030-01-01", null, 2));

        assertEquals(404, response.statusCode());
        assertEquals(0, schedules.size());
    }

    @Test
    @DisplayName("PUT with identity in the body different from the path: 400")
    void putIdentityMismatchReturnsBadRequest() throws Exception {
        addSample();

        HttpResponse<String> response = put("/api/schedules/CHIP001%7C2020-01-10",
                scheduleJson("CHIP001", "2020-02-01", null, 3));

        assertEquals(400, response.statusCode());
        assertEquals(4, schedules.size());
        assertTrue(schedules.findByIdentity("CHIP001|2020-02-01").isEmpty());
    }

    @Test
    @DisplayName("DELETE: 204 without a body, then GET returns 404")
    void deleteRemovesSchedule() throws Exception {
        addSample();

        HttpResponse<String> deleted = delete("/api/schedules/CHIP003%7C2022-05-15");

        assertEquals(204, deleted.statusCode());
        assertTrue(deleted.body().isEmpty());
        assertEquals(404, get("/api/schedules/CHIP003%7C2022-05-15").statusCode());
        assertEquals(3, schedules.size());
    }

    @Test
    @DisplayName("Unsupported methods: 405 in ApiError format")
    void unsupportedMethodReturnsMethodNotAllowed() throws Exception {
        HttpResponse<String> deleteCollection = delete("/api/schedules");
        HttpResponse<String> postItem = post("/api/schedules/CHIP001%7C2020-01-10", "{}");

        assertEquals(405, deleteCollection.statusCode());
        assertEquals("Method Not Allowed", error(deleteCollection).error());
        assertEquals("GET, POST", deleteCollection.headers().firstValue("Allow").orElseThrow());
        assertEquals(405, postItem.statusCode());
    }

    @Test
    @DisplayName("order=ASC and order=DESC produce mutually reversed lists")
    void ascAndDescAreMutuallyReversed() throws Exception {
        addSample();

        List<String> asc = ids(tree(get("/api/schedules?sort=feedingsPerDay&order=ASC")));
        List<String> desc = ids(tree(get("/api/schedules?sort=feedingsPerDay&order=DESC")));

        assertEquals(List.of(REX_2021, BOB_2020, MISTY_2022, BOB_2023), asc);
        assertEquals(asc.reversed(), desc);
    }

    @Test
    @DisplayName("Keeper name filter returns the expected subset")
    void keeperFilter() throws Exception {
        addSample();

        List<String> result = ids(tree(get("/api/schedules?keeper=olena&sort=startDate")));

        assertEquals(List.of(MISTY_2022, BOB_2023), result);
    }

    @Test
    @DisplayName("Start date range filter returns the expected subset")
    void startDateRangeFilter() throws Exception {
        addSample();

        List<String> result = ids(tree(get(
                "/api/schedules?startFrom=2021-01-01&startTo=2022-12-31&sort=startDate")));

        assertEquals(List.of(REX_2021, MISTY_2022), result);
    }

    @Test
    @DisplayName("Filter, sort, limit and offset combine in one request")
    void combinedFilterSortAndPagination() throws Exception {
        addSample();

        List<String> page = ids(tree(get("/api/schedules?sort=startDate&limit=2&offset=1")));
        List<String> combined = ids(tree(get(
                "/api/schedules?keeper=ivan&sort=feedingsPerDay&order=DESC&limit=1")));

        assertEquals(List.of(REX_2021, MISTY_2022), page);
        assertEquals(List.of(BOB_2020), combined);
    }

    @ParameterizedTest(name = "invalid query ?{0} gives 400")
    @ValueSource(strings = {
            "sort=color",
            "order=SIDEWAYS",
            "limit=-5",
            "limit=abc",
            "offset=-1",
            "startFrom=yesterday",
            "startFrom=2023-01-01&startTo=2020-01-01",
            "keeper=",
            "colour=black"
    })
    @DisplayName("Invalid query parameters give 400 with an explanation")
    void invalidQueryParametersReturnBadRequest(String query) throws Exception {
        addSample();

        HttpResponse<String> response = get("/api/schedules?" + query);

        assertEquals(400, response.statusCode());
        ApiError error = error(response);
        assertEquals("Bad Request", error.error());
        assertFalse(error.message().isBlank());
    }

    @Test
    @DisplayName("Stats endpoint returns average feedings per keeper")
    void statsReturnsAverageFeedingsByKeeper() throws Exception {
        addSample();

        HttpResponse<String> response = get("/api/schedules/stats");

        assertEquals(200, response.statusCode());
        JsonNode body = tree(response);
        assertEquals(2, body.size());
        List<Double> averages = new ArrayList<>();
        body.forEach(node -> averages.add(node.asDouble()));
        averages.sort(Double::compare);
        assertEquals(List.of(2.5, 4.5), averages);
    }

    @Test
    @DisplayName("Ukrainian keeper name survives POST and GET unchanged")
    void ukrainianTextRoundTrip() throws Exception {
        String body = """
                {
                  "animal": {
                    "chipNumber": "CHIP001",
                    "nickname": "Барсик",
                    "species": { "speciesCode": "CAT002", "commonName": "Cat", "diet": "CARNIVORE" },
                    "birthDate": "2016-05-23",
                    "health": "HEALTHY"
                  },
                  "keeper": { "employeeBadge": "K900", "fullName": "Оксана Іваненко", "hireDate": "2015-03-10" },
                  "startDate": "2024-05-01",
                  "endDate": null,
                  "feedingsPerDay": 2
                }""";

        HttpResponse<String> created = post("/api/schedules", body);

        assertEquals(201, created.statusCode());
        HttpResponse<String> fetched = get(location(created));
        assertEquals(tree(created), tree(fetched));
        assertTrue(tree(fetched).get("keeper").get("fullName").asText().startsWith("Оксана"));
        assertEquals("Барсик", tree(fetched).get("animal").get("nickname").asText());
        assertTrue(fetched.headers().firstValue("Content-Type").orElseThrow().toLowerCase()
                .contains("charset=utf-8"));
    }

    @Test
    @DisplayName("Concurrent POSTs with the same identity give exactly one 201 and the rest 409")
    void concurrentPostsOfSameIdentity() {
        int requests = 12;
        HttpRequest request = HttpRequest.newBuilder(uri("/api/schedules"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        scheduleJson("CHIP001", "2024-05-01", null, 3), StandardCharsets.UTF_8))
                .build();

        List<CompletableFuture<HttpResponse<String>>> futures = IntStream.range(0, requests)
                .mapToObj(i -> client.sendAsync(request, HttpResponse.BodyHandlers.ofString()))
                .toList();
        List<Integer> statuses = futures.stream()
                .map(CompletableFuture::join)
                .map(HttpResponse::statusCode)
                .toList();

        assertEquals(1, statuses.stream().filter(status -> status == 201).count());
        assertEquals(requests - 1, statuses.stream().filter(status -> status == 409).count());
        assertEquals(1, schedules.size());
    }
}