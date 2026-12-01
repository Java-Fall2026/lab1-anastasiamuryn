package ua.shelter.api;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ua.shelter.exception.BadRequestException;
import ua.shelter.exception.MethodNotAllowedException;
import ua.shelter.exception.NotFoundException;
import ua.shelter.model.CareSchedule;
import ua.shelter.repository.CareScheduleRepository;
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

public class CareScheduleServlet extends HttpServlet {

    private static final Set<String> FILTERS = Set.of("keeper", "startFrom", "startTo");

    private static final Comparator<CareSchedule> BY_START_THEN_ANIMAL =
            Comparator.comparing(CareSchedule::getStartDate).thenComparing(CareSchedule::getAnimal);

    private static final Map<String, Comparator<CareSchedule>> SORTS = Map.of(
            "startDate", BY_START_THEN_ANIMAL,
            "endDate", Comparator
                    .comparing(CareSchedule::getEndDate, Comparator.nullsLast(Comparator.<LocalDate>naturalOrder()))
                    .thenComparing(BY_START_THEN_ANIMAL),
            "feedingsPerDay", Comparator
                    .comparingInt(CareSchedule::getFeedingsPerDay)
                    .thenComparing(BY_START_THEN_ANIMAL),
            "keeper", Comparator
                    .<CareSchedule, String>comparing(schedule -> schedule.getKeeper().fullName())
                    .thenComparing(BY_START_THEN_ANIMAL),
            "animal", Comparator
                    .comparing(CareSchedule::getAnimal)
                    .thenComparing(CareSchedule::getStartDate));

    private final transient CareScheduleRepository repository;
    private final transient JsonSupport json;

    public CareScheduleServlet(CareScheduleRepository repository, JsonSupport json) {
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

        List<CareSchedule> items = sorted(params);

        Optional<String> keeper = params.text("keeper");
        if (keeper.isPresent()) {
            items = retain(items, repository.findByKeeperNameContaining(keeper.get()));
        }

        Optional<LocalDate> startFrom = params.date("startFrom");
        Optional<LocalDate> startTo = params.date("startTo");
        if (startFrom.isPresent() || startTo.isPresent()) {
            LocalDate from = startFrom.orElse(LocalDate.MIN);
            LocalDate to = startTo.orElse(LocalDate.MAX);
            if (from.isAfter(to)) {
                throw new BadRequestException("startFrom is after startTo: " + from + " > " + to,
                        "Дата startFrom не може бути пізніше за startTo");
            }
            items = retain(items, repository.findByStartDateBetween(from, to));
        }

        json.write(response, HttpServletResponse.SC_OK, params.paginate(items));
    }

    private void stats(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!request.getParameterMap().isEmpty()) {
            throw new BadRequestException("Stats endpoint takes no query parameters",
                    "Ендпоінт статистики не приймає параметрів запиту");
        }
        json.write(response, HttpServletResponse.SC_OK, repository.averageFeedingsByKeeper());
    }

    private void getOne(String id, HttpServletResponse response) throws IOException {
        CareSchedule schedule = repository.findByIdentity(id).orElseThrow(() -> notFound(id));
        json.write(response, HttpServletResponse.SC_OK, schedule);
    }

    private void create(HttpServletRequest request, HttpServletResponse response) throws IOException {
        CareSchedule schedule = json.readValid(request, CareSchedule.class);
        repository.add(schedule);
        String location = request.getContextPath() + request.getServletPath() + "/"
                + RequestPath.encodeSegment(repository.identityOf(schedule));
        response.setHeader("Location", location);
        json.write(response, HttpServletResponse.SC_CREATED, schedule);
    }

    private void update(String id, HttpServletRequest request, HttpServletResponse response) throws IOException {
        CareSchedule schedule = json.readValid(request, CareSchedule.class);
        String bodyIdentity = repository.identityOf(schedule);
        if (!id.equals(bodyIdentity)) {
            throw new BadRequestException(
                    "Identity in body '" + bodyIdentity + "' does not match path '" + id + "'",
                    "Тварина й дата початку в тілі запиту не збігаються з ідентифікатором у шляху");
        }
        if (!repository.replace(schedule)) {
            throw notFound(id);
        }
        json.write(response, HttpServletResponse.SC_OK, schedule);
    }

    private void delete(String id, HttpServletResponse response) {
        if (!repository.removeByIdentity(id)) {
            throw notFound(id);
        }
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private List<CareSchedule> sorted(QueryParams params) {
        Optional<Comparator<CareSchedule>> comparator = params.comparator(SORTS);
        if (comparator.isPresent()) {
            return repository.findAllSorted(comparator.get());
        }
        if (params.text(QueryParams.ORDER).isPresent()) {
            return repository.findAllSortedByIdentity(params.order());
        }
        return repository.findAll();
    }

    private static List<CareSchedule> retain(List<CareSchedule> items, List<CareSchedule> allowed) {
        Set<CareSchedule> keep = new HashSet<>(allowed);
        return items.stream().filter(keep::contains).toList();
    }

    private static NotFoundException notFound(String id) {
        return new NotFoundException("Care schedule not found: " + id,
                "Графік догляду '" + id + "' не знайдено");
    }

    private static MethodNotAllowedException notAllowed(HttpServletRequest request,
                                                        HttpServletResponse response, String allow) {
        response.setHeader("Allow", allow);
        return new MethodNotAllowedException(
                "Method " + request.getMethod() + " not allowed for " + request.getRequestURI(),
                "Метод " + request.getMethod() + " не підтримується для цього шляху");
    }
}