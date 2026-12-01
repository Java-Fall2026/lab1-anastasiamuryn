package ua.shelter;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.shelter.api.ApiServer;
import ua.shelter.io.AppConfig;
import ua.shelter.io.DataLoader;
import ua.shelter.io.FileStorage;
import ua.shelter.io.LoadResult;
import ua.shelter.model.Animal;
import ua.shelter.model.CareSchedule;
import ua.shelter.repository.AnimalRepository;
import ua.shelter.repository.CareScheduleRepository;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.NoSuchElementException;

public class Main {

    private static final Logger log = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        log.info("Application started");

        System.out.println("Читання конфігурації");
        int port;
        Path animalsFile;
        Path schedulesFile;
        Path animalsSaveFile;
        Path schedulesSaveFile;
        try {
            AppConfig config = AppConfig.fromClasspath();
            port = config.port("server.port");
            animalsFile = config.path("animals.file");
            schedulesFile = config.path("schedules.file");
            animalsSaveFile = config.path("animals.save.file");
            schedulesSaveFile = config.path("schedules.save.file");
        } catch (IOException | NoSuchElementException | IllegalArgumentException e) {
            log.error("Configuration error: {}", e.getMessage());
            System.out.println("Помилка конфігурації: " + e.getMessage());
            return;
        }
        log.info("Configuration loaded from app.properties");
        System.out.println("Порт сервера: " + port);
        System.out.println("Файл тварин: " + animalsFile);
        System.out.println("Файл графіків догляду: " + schedulesFile);
        System.out.println("Збереження тварин: " + animalsSaveFile);
        System.out.println("Збереження графіків догляду: " + schedulesSaveFile);

        AnimalRepository animalRepo = new AnimalRepository();
        CareScheduleRepository scheduleRepo = new CareScheduleRepository();

        System.out.println("\nЗавантаження файлів даних");
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            LoadResult animalsResult = new DataLoader<>(Animal.class, animalRepo, validator).load(animalsFile);
            printSummary(animalsFile, animalsResult);
            LoadResult schedulesResult = new DataLoader<>(CareSchedule.class, scheduleRepo, validator)
                    .load(schedulesFile);
            printSummary(schedulesFile, schedulesResult);
            LoadResult total = animalsResult.merge(schedulesResult);
            System.out.println("Разом: прочитано " + total.read() + ", додано " + total.added()
                    + ", відкинуто " + total.rejectedCount());
        }
        System.out.println("У репозиторіях: тварин " + animalRepo.size()
                + ", графіків догляду " + scheduleRepo.size());

        ApiServer server = new ApiServer(port, animalRepo, scheduleRepo);
        try {
            server.start();
        } catch (Exception e) {
            log.error("Server failed to start: {}", e.getMessage(), e);
            System.out.println("Не вдалося запустити сервер: " + e.getMessage());
            return;
        }

        Runtime.getRuntime().addShutdownHook(new Thread(
                () -> shutdown(server, animalRepo, scheduleRepo, animalsSaveFile, schedulesSaveFile),
                "shutdown-hook"));

        System.out.println("\nСервер запущено: http://localhost:" + server.port());
        System.out.println("Тварини: http://localhost:" + server.port() + "/api/animals");
        System.out.println("Графіки догляду: http://localhost:" + server.port() + "/api/schedules");
        System.out.println("Для зупинки натисніть Ctrl+C");
    }

    private static void shutdown(ApiServer server, AnimalRepository animalRepo,
                                 CareScheduleRepository scheduleRepo,
                                 Path animalsSaveFile, Path schedulesSaveFile) {
        System.out.println("\nЗупинка сервера");
        try {
            server.stop();
        } catch (Exception e) {
            log.error("Server failed to stop cleanly: {}", e.getMessage(), e);
            System.out.println("Помилка під час зупинки сервера: " + e.getMessage());
        }
        save(Animal.class, animalsSaveFile, animalRepo.findAll(), "тварин");
        save(CareSchedule.class, schedulesSaveFile, scheduleRepo.findAll(), "графіків догляду");
        System.out.println("Роботу завершено");
    }

    private static <T> void save(Class<T> type, Path file, List<T> items, String label) {
        try {
            new FileStorage<>(type).save(file, items);
            log.info("Saved {} items to {}", items.size(), file);
            System.out.println("Збережено " + label + ": " + items.size() + " -> " + file);
        } catch (IOException e) {
            log.error("Failed to save {}: {}", file, e.getMessage());
            System.out.println("Не вдалося зберегти " + label + ": " + e.getMessage());
        }
    }

    private static void printSummary(Path file, LoadResult result) {
        System.out.println("Файл " + file.getFileName() + ": прочитано " + result.read()
                + ", додано " + result.added() + ", відкинуто " + result.rejectedCount());
        result.rejected().forEach(rejection -> System.out.println("  " + rejection));
    }
}