package com.aifitness.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpServer;

/** Client Open Food Facts contro un server locale che imita le due API: nessuna chiamata reale. */
class OpenFoodFactsClientTest {

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> lastQuery = new AtomicReference<>();
    private final AtomicReference<String> lastUserAgent = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String body = "";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            lastQuery.set(exchange.getRequestURI().getRawPath() + "?" + exchange.getRequestURI().getRawQuery());
            lastUserAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private OpenFoodFactsClient client() {
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        return new OpenFoodFactsClient(RestClient.builder(), Clock.fixed(Instant.parse("2026-11-27T10:00:00Z"), ZoneOffset.UTC),
            url, url, "FormaAI-test/1");
    }

    @Test
    void searchMapsHitsAndCleansBrands() {
        body = """
            {"hits":[
              {"code":"5201054015452","brands":["xx:Fage"],"product_name":"Total 5%","product_name_it":"Fage Total 5% Grassi","serving_quantity":170},
              {"code":"123","brands":"Granarolo, granarolo","product_name":"Yogurt greco"},
              {"code":"999","product_name":"  "}
            ]}
            """;

        List<FoodItem> items = client().search("yogurt greco");

        assertEquals(2, items.size());
        assertEquals("Fage Total 5% Grassi", items.get(0).name());
        assertEquals("Fage", items.get(0).brand());
        assertEquals(170.0, items.get(0).servingGrams());
        assertTrue(items.get(0).needsDetails());
        assertNull(items.get(0).per100g());
        assertEquals("Granarolo, granarolo", items.get(1).brand());
        String query = URLDecoder.decode(lastQuery.get(), StandardCharsets.UTF_8);
        assertTrue(query.startsWith("/search?"), query);
        assertTrue(query.contains("q=yogurt greco"), query);
        assertEquals("FormaAI-test/1", lastUserAgent.get());
    }

    @Test
    void searchResultsAreCached() {
        body = "{\"hits\":[]}";
        OpenFoodFactsClient c = client();
        c.search("Pasta");
        c.search("pasta ");
        assertEquals(1, calls.get());
    }

    @Test
    void productReadsNutrimentsPer100g() {
        body = """
            {"status":1,"product":{"code":"8076809513753","product_name":"Pan di Stelle","brands":"Mulino Bianco",
              "serving_quantity":"28","nutriments":{"energy-kcal_100g":492,"proteins_100g":"7,6","carbohydrates_100g":64,
              "fat_100g":21.5,"fiber_100g":4.444}}}
            """;

        FoodItem item = client().product("8076809513753").orElseThrow();

        assertEquals("Pan di Stelle", item.name());
        assertEquals("Mulino Bianco", item.brand());
        assertEquals(28.0, item.servingGrams());
        assertEquals(492.0, item.per100g().kcal());
        assertEquals(7.6, item.per100g().proteinG());
        assertEquals(4.4, item.per100g().fiberG());
        assertTrue(lastQuery.get().startsWith("/api/v2/product/8076809513753.json"));
    }

    @Test
    void productWithOnlyKilojoulesIsConverted() {
        body = """
            {"status":1,"product":{"code":"1","product_name":"Succo","nutriments":{"energy_100g":200,"proteins_100g":0.5}}}
            """;
        FoodItem item = client().product("1234").orElseThrow();
        assertEquals(47.8, item.per100g().kcal());
        assertEquals(0.0, item.per100g().carbsG());
        assertNull(item.per100g().fiberG());
    }

    @Test
    void productWithoutEnergyOrMissingIsEmpty() {
        body = "{\"status\":1,\"product\":{\"code\":\"1\",\"product_name\":\"X\",\"nutriments\":{}}}";
        assertTrue(client().product("1111").isEmpty());

        status = 404;
        body = "{\"status\":0}";
        assertTrue(client().product("2222").isEmpty());
    }

    @Test
    void serverErrorsAreUnavailableAndNotCached() {
        status = 503;
        body = "{}";
        OpenFoodFactsClient c = client();
        assertThrows(OpenFoodFactsClient.UnavailableException.class, () -> c.search("pasta"));
        assertThrows(OpenFoodFactsClient.UnavailableException.class, () -> c.search("pasta"));
        assertEquals(2, calls.get());
    }
}
