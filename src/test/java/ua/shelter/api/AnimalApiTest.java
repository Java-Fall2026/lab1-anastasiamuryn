package ua.shelter.api;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

class AnimalApiTest extends ApiTestSupport {

    private void addSample() {
        animals.add(newAnimal("CHIP001", "Bob", "2016-05-23", "HEALTHY"));
        animals.add(newAnimal("CHIP002", "Rex", "2019-02-14", "UNDER_TREATMENT"));
        animals.add(newAnimal("CHIP003", "Misty", "2021-07-01", "HEALTHY"));
        animals.add(newAnimal("CHIP005", "Luna", "2023-04-12", "QUARANTINE"));
    }

    private static List<String> chips(JsonNode array) {
        List<String> result = new ArrayList<>();
        array.forEach(node -> result.add(node.get("chipNumber").asText()));
        return result;
    }

    @Test
    @DisplayName("GET collection: 200, array of expected length, JSON content type with UTF-8")
    void getCollectionReturnsArray() throws Exception {
        addSample();

        HttpResponse<String> response = get("/api/animals");

        assertEquals(200, response.statusCode());
        String contentType = response.headers().firstValue("Content-Type").orElseThrow().toLowerCase();
        assertTrue(contentType.contains("application/json"));
        assertTrue(contentType.contains("charset=utf-8"));
        JsonNode body = tree(response);
        assertTrue(body.isArray());
        assertEquals(4, body.size());
    }

    @Test
    @DisplayName("GET by identity: 200 for an existing animal")
    void getExistingAnimal() throws Exception {
        addSample();

        HttpResponse<String> response = get("/api/animals/CHIP002");

        assertEquals(200, response.statusCode());
        assertEquals("Rex", tree(response).get("nickname").asText());
        assertEquals("2019-02-14", tree(response).get("birthDate").asText());
    }

    @Test
    @DisplayName("GET by identity: 404 with an ApiError body for a missing animal")
    void getMissingAnimalReturnsApiError() throws Exception {
        HttpResponse<String> response = get("/api/animals/CHIP999");

        assertEquals(404, response.statusCode());
        ApiError error = error(response);
        assertEquals(404, error.status());
        assertEquals("Not Found", error.error());
        assertEquals("/api/animals/CHIP999", error.path());
        assertTrue(error.violations().isEmpty());
    }

    @Test
    @DisplayName("POST valid animal: 201, Location, and GET by Location returns the same object")
    void postCreatesAnimal() throws Exception {
        HttpResponse<String> created = post("/api/animals", animalJson("CHIP200", "Rex", "2020-01-01", "HEALTHY"));

        assertEquals(201, created.statusCode());
        assertEquals("/api/animals/CHIP200", location(created));
        HttpResponse<String> fetched = get(location(created));
        assertEquals(200, fetched.statusCode());
        assertEquals(tree(created), tree(fetched));
        assertEquals(1, animals.size());
    }

    @Test
    @DisplayName("POST invalid animal: 400 with all violations and the repository unchanged")
    void postInvalidAnimalReportsAllViolations() throws Exception {
        String body = """
                {
                  "chipNumber": "CHIP201",
                  "nickname": "A",
                  "species": { "speciesCode": "DOG001", "commonName": "Dog", "diet": "PLANTS" },
                  "birthDate": "2999-01-01",
                  "health": "SICK"
                }""";

        HttpResponse<String> response = post("/api/animals", body);

        assertEquals(400, response.statusCode());
        ApiError error = error(response);
        Set<String> fields = error.violations().stream()
                .map(ApiError.Violation::field)
                .collect(Collectors.toSet());
        assertEquals(4, error.violations().size());
        assertEquals(Set.of("nickname", "species.diet", "birthDate", "health"), fields);
        assertEquals(0, animals.size());
    }

    @Test
    @DisplayName("POST duplicate animal: 409 and the repository size is unchanged")
    void postDuplicateReturnsConflict() throws Exception {
        animals.add(newAnimal("CHIP001", "Bob", "2016-05-23", "HEALTHY"));

        HttpResponse<String> response = post("/api/animals", animalJson("CHIP001", "Bobby", "2020-01-01", "HEALTHY"));

        assertEquals(409, response.statusCode());
        assertEquals("Conflict", error(response).error());
        assertEquals(1, animals.size());
        assertEquals("Bob", animals.findByIdentity("CHIP001").orElseThrow().getNickname());
    }

    @Test
    @DisplayName("POST syntactically broken JSON: 400, not 500")
    void postBrokenJsonReturnsBadRequest() throws Exception {
        HttpResponse<String> response = post("/api/animals", "{ \"chipNumber\": \"CHIP202\", \"nickname\": ");

        assertEquals(400, response.statusCode());
        assertEquals("Bad Request", error(response).error());
        assertEquals(0, animals.size());
    }

    @Test
    @DisplayName("POST JSON of the wrong type: 400, not 500")
    void postWrongJsonTypeReturnsBadRequest() throws Exception {
        assertEquals(400, post("/api/animals", "[\"CHIP203\"]").statusCode());
        assertEquals(400, post("/api/animals",
                animalJson("CHIP204", "Rex", "not-a-date", "HEALTHY")).statusCode());
        assertEquals(0, animals.size());
    }

    @Test
    @DisplayName("POST with Content-Type text/plain: 415")
    void postWrongContentTypeReturnsUnsupportedMediaType() throws Exception {
        HttpResponse<String> response = send("POST", "/api/animals", "text/plain", "CHIP205");

        assertEquals(415, response.statusCode());
        assertEquals("Unsupported Media Type", error(response).error());
        assertEquals(0, animals.size());
    }

    @Test
    @DisplayName("PUT existing animal: 200 and the change is visible in GET")
    void putUpdatesAnimal() throws Exception {
        animals.add(newAnimal("CHIP001", "Bob", "2020-01-01", "HEALTHY"));

        HttpResponse<String> response = put("/api/animals/CHIP001",
                animalJson("CHIP001", "Bob", "2020-01-01", "QUARANTINE"));

        assertEquals(200, response.statusCode());
        assertEquals("QUARANTINE", tree(get("/api/animals/CHIP001")).get("health").asText());
        assertEquals("QUARANTINE", animals.findByIdentity("CHIP001").orElseThrow().getHealth());
    }

    @Test
    @DisplayName("PUT missing animal: 404")
    void putMissingAnimalReturnsNotFound() throws Exception {
        HttpResponse<String> response = put("/api/animals/CHIP999",
                animalJson("CHIP999", "Ghost", "2020-01-01", "HEALTHY"));

        assertEquals(404, response.statusCode());
        assertEquals(0, animals.size());
    }

    @Test
    @DisplayName("PUT with identity in the body different from the path: 400")
    void putIdentityMismatchReturnsBadRequest() throws Exception {
        animals.add(newAnimal("CHIP001", "Bob", "2020-01-01", "HEALTHY"));

        HttpResponse<String> response = put("/api/animals/CHIP001",
                animalJson("CHIP002", "Bob", "2020-01-01", "HEALTHY"));

        assertEquals(400, response.statusCode());
        assertEquals(1, animals.size());
        assertTrue(animals.findByIdentity("CHIP002").isEmpty());
    }

    @Test
    @DisplayName("DELETE: 204 without a body, then GET returns 404")
    void deleteRemovesAnimal() throws Exception {
        animals.add(newAnimal("CHIP001", "Bob", "2020-01-01", "HEALTHY"));

        HttpResponse<String> deleted = delete("/api/animals/CHIP001");

        assertEquals(204, deleted.statusCode());
        assertTrue(deleted.body().isEmpty());
        assertEquals(404, get("/api/animals/CHIP001").statusCode());
        assertEquals(0, animals.size());
    }

    @Test
    @DisplayName("Unsupported method: 405 in ApiError format")
    void unsupportedMethodReturnsMethodNotAllowed() throws Exception {
        HttpResponse<String> patch = send("PATCH", "/api/animals", null, null);
        HttpResponse<String> deleteCollection = delete("/api/animals");
        HttpResponse<String> postItem = post("/api/animals/CHIP001", "{}");

        assertEquals(405, patch.statusCode());
        assertEquals("Method Not Allowed", error(patch).error());
        assertEquals("GET, POST", patch.headers().firstValue("Allow").orElseThrow());
        assertEquals(405, deleteCollection.statusCode());
        assertEquals(405, postItem.statusCode());
    }

    @Test
    @DisplayName("Unknown path: 404 in ApiError format, not an HTML page")
    void unknownPathReturnsApiError() throws Exception {
        HttpResponse<String> unknown = get("/api/unknown");
        HttpResponse<String> extraSegment = get("/api/animals/CHIP001/extra");

        assertEquals(404, unknown.statusCode());
        assertEquals("/api/unknown", error(unknown).path());
        assertEquals(404, extraSegment.statusCode());
        assertEquals("Not Found", error(extraSegment).error());
    }

    @Test
    @DisplayName("order=ASC and order=DESC produce mutually reversed lists")
    void ascAndDescAreMutuallyReversed() throws Exception {
        addSample();

        List<String> asc = chips(tree(get("/api/animals?sort=nickname&order=ASC")));
        List<String> desc = chips(tree(get("/api/animals?sort=nickname&order=DESC")));

        assertEquals(List.of("CHIP001", "CHIP005", "CHIP003", "CHIP002"), asc);
        assertEquals(asc.reversed(), desc);
    }

    @Test
    @DisplayName("order without sort sorts by identity")
    void orderWithoutSortSortsByIdentity() throws Exception {
        addSample();

        List<String> desc = chips(tree(get("/api/animals?order=DESC")));

        assertEquals(List.of("CHIP005", "CHIP003", "CHIP002", "CHIP001"), desc);
    }

    @ParameterizedTest(name = "invalid query ?{0} gives 400")
    @ValueSource(strings = {
            "sort=color",
            "order=SIDEWAYS",
            "limit=-5",
            "limit=abc",
            "offset=-1",
            "bornFrom=yesterday",
            "bornFrom=2023-01-01&bornTo=2020-01-01",
            "colour=black",
            "limit=1&limit=2"
    })
    @DisplayName("Invalid query parameters give 400 with an explanation")
    void invalidQueryParametersReturnBadRequest(String query) throws Exception {
        addSample();

        HttpResponse<String> response = get("/api/animals?" + query);

        assertEquals(400, response.statusCode());
        ApiError error = error(response);
        assertEquals("Bad Request", error.error());
        assertFalse(error.message().isBlank());
    }

    @Test
    @DisplayName("Birth date range filter returns the expected subset")
    void birthDateRangeFilter() throws Exception {
        addSample();

        List<String> result = chips(tree(get(
                "/api/animals?bornFrom=2019-01-01&bornTo=2022-12-31&sort=birthDate")));

        assertEquals(List.of("CHIP002", "CHIP003"), result);
    }

    @Test
    @DisplayName("Text filter, sort and limit combine in one request")
    void combinedFilterSortAndLimit() throws Exception {
        addSample();

        List<String> result = chips(tree(get("/api/animals?nickname=u&sort=birthDate&order=DESC&limit=1")));

        assertEquals(List.of("CHIP005"), result);
    }

    @Test
    @DisplayName("limit and offset return the expected page")
    void paginationReturnsExpectedPage() throws Exception {
        addSample();

        List<String> page = chips(tree(get("/api/animals?sort=chipNumber&limit=2&offset=1")));
        List<String> beyond = chips(tree(get("/api/animals?offset=100")));

        assertEquals(List.of("CHIP002", "CHIP003"), page);
        assertTrue(beyond.isEmpty());
    }

    @Test
    @DisplayName("Stats endpoint returns counts by health")
    void statsReturnsCountsByHealth() throws Exception {
        addSample();

        HttpResponse<String> response = get("/api/animals/stats");

        assertEquals(200, response.statusCode());
        JsonNode body = tree(response);
        assertEquals(2, body.get("HEALTHY").asInt());
        assertEquals(1, body.get("UNDER_TREATMENT").asInt());
        assertEquals(1, body.get("QUARANTINE").asInt());
    }

    @Test
    @DisplayName("Ukrainian text survives POST and GET unchanged")
    void ukrainianTextRoundTrip() throws Exception {
        HttpResponse<String> created = post("/api/animals", animalJson("CHIP300", "Барсик", "2023-03-15", "HEALTHY"));

        assertEquals(201, created.statusCode());
        HttpResponse<String> fetched = get(location(created));
        assertEquals("Барсик", tree(fetched).get("nickname").asText());
        assertEquals("Барсик", animals.findByIdentity("CHIP300").orElseThrow().getNickname());
        assertTrue(fetched.headers().firstValue("Content-Type").orElseThrow().toLowerCase()
                .contains("charset=utf-8"));
    }

    @Test
    @DisplayName("Concurrent POSTs with the same identity give exactly one 201 and the rest 409")
    void concurrentPostsOfSameIdentity() {
        int requests = 12;
        HttpRequest request = HttpRequest.newBuilder(uri("/api/animals"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        animalJson("CHIP400", "Rex", "2020-01-01", "HEALTHY"), StandardCharsets.UTF_8))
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
        assertEquals(1, animals.size());
    }
}