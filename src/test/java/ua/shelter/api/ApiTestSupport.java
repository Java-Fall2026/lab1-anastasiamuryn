package ua.shelter.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import ua.shelter.io.MapperConfig;
import ua.shelter.model.Animal;
import ua.shelter.model.CareSchedule;
import ua.shelter.model.Keeper;
import ua.shelter.model.Species;
import ua.shelter.repository.AnimalRepository;
import ua.shelter.repository.CareScheduleRepository;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

abstract class ApiTestSupport {

    protected static final Species DOG = new Species("DOG001", "Dog", "CARNIVORE");
    protected static final Species CAT = new Species("CAT002", "Cat", "CARNIVORE");
    protected static final Keeper IVAN = new Keeper("K100", "Ivan Petrenko", LocalDate.of(2015, 3, 10));
    protected static final Keeper OLENA = new Keeper("K200", "Olena Shevchenko", LocalDate.of(2018, 9, 1));

    protected AnimalRepository animals;
    protected CareScheduleRepository schedules;
    protected ApiServer server;
    protected HttpClient client;
    protected ObjectMapper mapper;

    @BeforeEach
    void startServer() throws Exception {
        animals = new AnimalRepository();
        schedules = new CareScheduleRepository();
        server = new ApiServer(0, animals, schedules);
        server.start();
        client = HttpClient.newHttpClient();
        mapper = MapperConfig.createJsonMapper();
    }

    @AfterEach
    void stopServer() throws Exception {
        client.close();
        server.stop();
    }

    protected URI uri(String pathAndQuery) {
        return URI.create("http://localhost:" + server.port() + pathAndQuery);
    }

    protected HttpResponse<String> send(String method, String path, String contentType, String body)
            throws Exception {
        HttpRequest.BodyPublisher publisher = body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8);
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).method(method, publisher);
        if (contentType != null) {
            builder.header("Content-Type", contentType);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    protected HttpResponse<String> get(String path) throws Exception {
        return send("GET", path, null, null);
    }

    protected HttpResponse<String> post(String path, String json) throws Exception {
        return send("POST", path, "application/json", json);
    }

    protected HttpResponse<String> put(String path, String json) throws Exception {
        return send("PUT", path, "application/json", json);
    }

    protected HttpResponse<String> delete(String path) throws Exception {
        return send("DELETE", path, null, null);
    }

    protected JsonNode tree(HttpResponse<String> response) throws Exception {
        return mapper.readTree(response.body());
    }

    protected ApiError error(HttpResponse<String> response) throws Exception {
        return mapper.readValue(response.body(), ApiError.class);
    }

    protected static String location(HttpResponse<String> response) {
        return response.headers().firstValue("Location").orElseThrow();
    }

    protected static Animal newAnimal(String chip, String nickname, String birthDate, String health) {
        return Animal.of(chip, nickname, DOG, LocalDate.parse(birthDate), health);
    }

    protected static CareSchedule newSchedule(Animal animal, Keeper keeper, String start, String end,
                                              int feedings) {
        LocalDate endDate = end == null ? null : LocalDate.parse(end);
        return CareSchedule.of(animal, keeper, LocalDate.parse(start), endDate, feedings);
    }

    protected static String animalJson(String chip, String nickname, String birthDate, String health) {
        return """
                {
                  "chipNumber": "%s",
                  "nickname": "%s",
                  "species": { "speciesCode": "DOG001", "commonName": "Dog", "diet": "CARNIVORE" },
                  "birthDate": "%s",
                  "health": "%s"
                }""".formatted(chip, nickname, birthDate, health);
    }

    protected static String scheduleJson(String chip, String startDate, String endDate, int feedings) {
        String end = endDate == null ? "null" : "\"" + endDate + "\"";
        return """
                {
                  "animal": {
                    "chipNumber": "%s",
                    "nickname": "Bob",
                    "species": { "speciesCode": "DOG001", "commonName": "Dog", "diet": "CARNIVORE" },
                    "birthDate": "2016-05-23",
                    "health": "HEALTHY"
                  },
                  "keeper": { "employeeBadge": "K100", "fullName": "Ivan Petrenko", "hireDate": "2015-03-10" },
                  "startDate": "%s",
                  "endDate": %s,
                  "feedingsPerDay": %d
                }""".formatted(chip, startDate, end, feedings);
    }
}