package ua.shelter.api;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ua.shelter.exception.BadRequestException;
import ua.shelter.exception.MethodNotAllowedException;
import ua.shelter.exception.NotFoundException;
import ua.shelter.model.Animal;
import ua.shelter.repository.AnimalRepository;
import ua.shelter.util.ShelterUtils;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public class AnimalServlet extends HttpServlet {

    private static final Set<String> FILTERS = Set.of("nickname", "bornFrom", "bornTo");

    private static final Map<String, Comparator<Animal>> SORTS = Map.of(
            "chipNumber", Comparator.comparing(Animal::getChipNumber),
            "nickname", Comparator.comparing(Animal::getNickname).thenComparing(Animal::getChipNumber),
            "birthDate", Comparator.comparing(Animal::getBirthDate).thenComparing(Animal::getChipNumber),
            "health", Comparator.comparing(Animal::getHealth).thenComparing(Animal::getChipNumber));

    private final transient AnimalRepository repository;
    private final transient JsonSupport json;

    public AnimalServlet(AnimalRepository repository, JsonSupport json) {
        this.repository = Objects.requireNonNull(repository, "Repository must not be null");
        this.json = Objects.requireNonNull(json, "JsonSupport must not be null");
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RequestPath path = RequestPath.parse(request);
        String method = request.getMethod();
        if (path.isCollection()) {
            switch (method) {
                case "GET" -> list(request, response);
                case "POST" -> create(request, response);
                default -> throw notAllowed(request, response, "GET, POST");
            }
        } else if (path.isStats()) {
            if (!"GET".equals(method)) {
                throw notAllowed(request, response, "GET");
            }
            stats(request, response);
        } else {
            String id = ShelterUtils.normalize(path.identity());
            switch (method) {
                case "GET" -> getOne(id, response);
                case "PUT" -> update(id, request, response);
                case "DELETE" -> delete(id, response);
                default -> throw notAllowed(request, response, "GET, PUT, DELETE");
            }
        }
    }

    private void list(HttpServletRequest request, HttpServletResponse response) throws IOException {
        QueryParams params = QueryParams.parse(request, FILTERS);

        List<Animal> items = sorted(params);

        Optional<String> nickname = params.text("nickname");
        if (nickname.isPresent()) {
            items = retain(items, repository.findByNicknameContaining(nickname.get()));
        }

        Optional<LocalDate> bornFrom = params.date("bornFrom");
        Optional<LocalDate> bornTo = params.date("bornTo");
        if (bornFrom.isPresent() || bornTo.isPresent()) {
            LocalDate from = bornFrom.orElse(LocalDate.MIN);
            LocalDate to = bornTo.orElse(LocalDate.MAX);
            if (from.isAfter(to)) {
                throw new BadRequestException("bornFrom is after bornTo: " + from + " > " + to,
                        "Дата bornFrom не може бути пізніше за bornTo");
            }
            items = retain(items, repository.findByBirthDateBetween(from, to));
        }

        json.write(response, HttpServletResponse.SC_OK, params.paginate(items));
    }

    private void stats(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!request.getParameterMap().isEmpty()) {
            throw new BadRequestException("Stats endpoint takes no query parameters",
                    "Ендпоінт статистики не приймає параметрів запиту");
        }
        json.write(response, HttpServletResponse.SC_OK, repository.countByHealth());
    }

    private void getOne(String id, HttpServletResponse response) throws IOException {
        Animal animal = repository.findByIdentity(id).orElseThrow(() -> notFound(id));
        json.write(response, HttpServletResponse.SC_OK, animal);
    }

    private void create(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Animal animal = json.readValid(request, Animal.class);
        repository.add(animal);
        String location = request.getContextPath() + request.getServletPath() + "/"
                + RequestPath.encodeSegment(repository.identityOf(animal));
        response.setHeader("Location", location);
        json.write(response, HttpServletResponse.SC_CREATED, animal);
    }

    private void update(String id, HttpServletRequest request, HttpServletResponse response) throws IOException {
        Animal animal = json.readValid(request, Animal.class);
        String bodyIdentity = repository.identityOf(animal);
        if (!id.equals(bodyIdentity)) {
            throw new BadRequestException(
                    "Identity in body '" + bodyIdentity + "' does not match path '" + id + "'",
                    "Номер чіпа в тілі запиту не збігається з номером у шляху");
        }
        if (!repository.replace(animal)) {
            throw notFound(id);
        }
        json.write(response, HttpServletResponse.SC_OK, animal);
    }

    private void delete(String id, HttpServletResponse response) {
        if (!repository.removeByIdentity(id)) {
            throw notFound(id);
        }
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private List<Animal> sorted(QueryParams params) {
        Optional<Comparator<Animal>> comparator = params.comparator(SORTS);
        if (comparator.isPresent()) {
            return repository.findAllSorted(comparator.get());
        }
        if (params.text(QueryParams.ORDER).isPresent()) {
            return repository.findAllSortedByIdentity(params.order());
        }
        return repository.findAll();
    }

    private static List<Animal> retain(List<Animal> items, List<Animal> allowed) {
        Set<Animal> keep = new HashSet<>(allowed);
        return items.stream().filter(keep::contains).toList();
    }

    private static NotFoundException notFound(String id) {
        return new NotFoundException("Animal not found: " + id,
                "Тварину з номером чіпа '" + id + "' не знайдено");
    }

    private static MethodNotAllowedException notAllowed(HttpServletRequest request,
                                                        HttpServletResponse response, String allow) {
        response.setHeader("Allow", allow);
        return new MethodNotAllowedException(
                "Method " + request.getMethod() + " not allowed for " + request.getRequestURI(),
                "Метод " + request.getMethod() + " не підтримується для цього шляху");
    }
}