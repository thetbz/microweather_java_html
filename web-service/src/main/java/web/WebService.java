package web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.Executors;

public final class WebService {
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/health", exchange -> send(exchange, 200, "application/json; charset=utf-8", "{\"status\":\"ok\"}"));
        server.createContext("/api/temperature", exchange -> proxy(exchange, 8081, "/temperature"));
        server.createContext("/api/precipitation", exchange -> proxy(exchange, 8082, "/precipitation"));
        server.createContext("/api/wind", exchange -> proxy(exchange, 8083, "/wind"));
        server.createContext("/", WebService::index);
        server.start();
        System.out.println("Web service escuchando en http://localhost:8080");
    }

    private static void index(HttpExchange exchange) throws IOException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            send(exchange, 405, "text/plain; charset=utf-8", "Método no permitido.");
            return;
        }
        try (var page = WebService.class.getResourceAsStream("/index.html")) {
            if (page == null) {
                send(exchange, 500, "text/plain; charset=utf-8", "No se encontró la interfaz web.");
                return;
            }
            send(exchange, 200, "text/html; charset=utf-8", new String(page.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static void proxy(HttpExchange exchange, int port, String path) throws IOException {
        if (!"GET".equals(exchange.getRequestMethod())) {
            send(exchange, 405, "application/json; charset=utf-8", "{\"error\":\"Método no permitido.\"}");
            return;
        }
        String city = queryParam(exchange.getRequestURI().getRawQuery(), "city");
        if (city == null || city.isBlank() || city.length() > 100) {
            send(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"Introduce una ciudad válida.\"}");
            return;
        }
        try {
            String url = "http://localhost:" + port + path + "?city="
                    + URLEncoder.encode(city, StandardCharsets.UTF_8);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(20))
                    .GET()
                    .build();
            HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            send(exchange, response.statusCode(), "application/json; charset=utf-8", response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            send(exchange, 502, "application/json; charset=utf-8", "{\"error\":\"La consulta fue interrumpida.\"}");
        } catch (IOException e) {
            System.err.println("No se pudo contactar con el servicio del puerto " + port + ": " + e.getMessage());
            send(exchange, 502, "application/json; charset=utf-8", "{\"error\":\"El servicio meteorológico no está disponible.\"}");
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

    private static void send(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
