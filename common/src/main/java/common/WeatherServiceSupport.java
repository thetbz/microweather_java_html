package common;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

public final class WeatherServiceSupport {
    private WeatherServiceSupport() {}

    public static void start(String name, int port, String path, WeatherHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/health", exchange -> respond(exchange, 200, Map.of("status", "ok")));
        server.createContext(path, exchange -> handle(exchange, name, handler));
        server.start();
        System.out.println(name + " escuchando en http://localhost:" + port);
    }

    private static void handle(HttpExchange exchange, String name, WeatherHandler handler) throws IOException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            respond(exchange, 405, Map.of("error", "Método no permitido."));
            return;
        }

        String city = queryParam(exchange.getRequestURI().getRawQuery(), "city");
        if (city == null || city.isBlank() || city.length() > 100) {
            respond(exchange, 400, Map.of("error", "Introduce una ciudad (máximo 100 caracteres)."));
            return;
        }

        try {
            respond(exchange, 200, handler.get(city.trim()));
        } catch (OpenMeteoClient.CityNotFoundException e) {
            respond(exchange, 404, Map.of("error", "No se encontró la ciudad. Prueba con otro nombre."));
        } catch (Exception e) {
            System.err.println("Error en " + name + ": " + e.getMessage());
            respond(exchange, 502, Map.of("error", "No se pudieron consultar los datos meteorológicos. Inténtalo de nuevo más tarde."));
        }
    }

    private static String queryParam(String rawQuery, String key) {
        if (rawQuery == null) return null;
        for (String part : rawQuery.split("&")) {
            String[] pair = part.split("=", 2);
            if (pair.length == 2 && pair[0].equals(key)) {
                return java.net.URLDecoder.decode(pair[1], StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static void respond(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = Json.stringify(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    @FunctionalInterface
    public interface WeatherHandler {
        Map<String, Object> get(String city) throws Exception;
    }
}
