package ua.shelter.api;

import jakarta.servlet.DispatcherType;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.eclipse.jetty.ee10.servlet.FilterHolder;
import org.eclipse.jetty.ee10.servlet.ServletContextHandler;
import org.eclipse.jetty.ee10.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ua.shelter.io.MapperConfig;
import ua.shelter.repository.AnimalRepository;
import ua.shelter.repository.CareScheduleRepository;

import java.util.EnumSet;
import java.util.Objects;

public class ApiServer {

    private static final Logger log = LoggerFactory.getLogger(ApiServer.class);

    private final int configuredPort;
    private final Server server;
    private final ServerConnector connector;
    private final ValidatorFactory validatorFactory;

    public ApiServer(int port, AnimalRepository animals, CareScheduleRepository schedules) {
        Objects.requireNonNull(animals, "Animal repository must not be null");
        Objects.requireNonNull(schedules, "Schedule repository must not be null");
        this.configuredPort = port;
        this.validatorFactory = Validation.buildDefaultValidatorFactory();

        JsonSupport json = new JsonSupport(MapperConfig.createJsonMapper(), validatorFactory.getValidator());

        ServletContextHandler context = new ServletContextHandler();
        context.setContextPath("/");

        EnumSet<DispatcherType> dispatchers = EnumSet.of(DispatcherType.REQUEST);
        context.addFilter(new FilterHolder(new LoggingFilter()), "/*", dispatchers);
        context.addFilter(new FilterHolder(new ErrorHandlingFilter(json)), "/*", dispatchers);

        context.addServlet(new ServletHolder(new AnimalServlet(animals, json)), "/api/animals/*");
        context.addServlet(new ServletHolder(new CareScheduleServlet(schedules, json)), "/api/schedules/*");
        context.addServlet(new ServletHolder(new NotFoundServlet()), "/");

        this.server = new Server();
        this.connector = new ServerConnector(server);
        this.connector.setPort(port);
        this.server.addConnector(connector);
        this.server.setHandler(context);
    }

    public void start() throws Exception {
        server.start();
        log.info("Server started on port {}", port());
    }

    public void stop() throws Exception {
        try {
            server.stop();
        } finally {
            validatorFactory.close();
        }
        log.info("Server stopped");
    }

    public int port() {
        int actual = connector.getLocalPort();
        return actual > 0 ? actual : configuredPort;
    }
}