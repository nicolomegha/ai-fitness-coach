package com.aifitness.nutrition;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Prodotti confezionati da Open Food Facts (dati aperti, licenza ODbL).
 *
 * <ul>
 *   <li>Ricerca: search.openfoodfacts.org, rapida ma senza valori nutrizionali.</li>
 *   <li>Dettaglio: API v2 del singolo prodotto, con i valori per 100 g.</li>
 * </ul>
 *
 * Alle chiamate esterne arriva solo il testo cercato o il codice del prodotto, mai dati
 * dell'utente. Risultati in cache per un'ora: meno chiamate e rispetto dei limiti del servizio.
 */
@Component
public class OpenFoodFactsClient {

    static final int SEARCH_RESULTS = 12;
    private static final Duration CACHE_TTL = Duration.ofHours(1);
    private static final int CACHE_SIZE = 500;

    private final RestClient search;
    private final RestClient products;
    private final Clock clock;
    private final Cache<List<FoodItem>> searchCache = new Cache<>();
    private final Cache<Optional<FoodItem>> productCache = new Cache<>();

    public OpenFoodFactsClient(
            RestClient.Builder builder,
            Clock clock,
            @Value("${app.food.search-url:https://search.openfoodfacts.org}") String searchUrl,
            @Value("${app.food.product-url:https://world.openfoodfacts.org}") String productUrl,
            @Value("${app.food.user-agent:FormaAI/0.1}") String userAgent
    ) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(8));
        // Open Food Facts chiede un User-Agent che identifichi l'applicazione.
        RestClient.Builder base = builder.clone().requestFactory(factory)
            .defaultHeader(HttpHeaders.USER_AGENT, userAgent);
        this.search = base.clone().baseUrl(searchUrl).build();
        this.products = base.clone().baseUrl(productUrl).build();
        this.clock = clock;
    }

    /** Prodotti che corrispondono al testo, senza valori nutrizionali ({@code needsDetails}). */
    public List<FoodItem> search(String query) {
        String q = query.trim();
        return searchCache.get(q.toLowerCase(), () -> {
            SearchResponse res = call(() -> search.get()
                .uri(u -> u.path("/search")
                    .queryParam("q", q)
                    .queryParam("page_size", SEARCH_RESULTS)
                    .queryParam("langs", "it")
                    .queryParam("fields", "code,product_name,product_name_it,brands,quantity,serving_quantity")
                    .build())
                .retrieve()
                .body(SearchResponse.class));
            if (res == null || res.hits() == null) return List.of();
            return res.hits().stream()
                .filter(h -> h.code() != null && displayName(h.productNameIt(), h.productName()) != null)
                .map(h -> new FoodItem("OFF", h.code(), displayName(h.productNameIt(), h.productName()),
                    brands(h.brands()), h.servingQuantity(), null, true))
                .toList();
        });
    }

    /** Prodotto con i valori per 100 g; vuoto se non esiste o se mancano le calorie. */
    public Optional<FoodItem> product(String code) {
        return productCache.get(code, () -> {
            JsonNode res;
            try {
                res = call(() -> products.get()
                    .uri("/api/v2/product/{code}.json?fields=code,product_name,product_name_it,brands,nutriments,serving_quantity",
                        code)
                    .retrieve()
                    .body(JsonNode.class));
            } catch (NotFound e) {
                return Optional.empty();
            }
            if (res == null || res.path("status").asInt(0) != 1) return Optional.empty();
            return parseProduct(res.path("product"));
        });
    }

    static Optional<FoodItem> parseProduct(JsonNode p) {
        String name = displayName(text(p, "product_name_it"), text(p, "product_name"));
        JsonNode n = p.path("nutriments");
        Double kcal = number(n, "energy-kcal_100g");
        if (kcal == null) {
            Double kj = number(n, "energy-kj_100g");
            if (kj == null) kj = number(n, "energy_100g"); // "energy" è in kJ
            kcal = kj == null ? null : kj / 4.184;
        }
        if (name == null || kcal == null) return Optional.empty();
        Double serving = number(p, "serving_quantity");
        return Optional.of(new FoodItem("OFF", text(p, "code"), name, brands(text(p, "brands")),
            serving != null && serving > 0 ? serving : null,
            new FoodItem.Per100g(round1(kcal), round1(orZero(number(n, "proteins_100g"))),
                round1(orZero(number(n, "carbohydrates_100g"))), round1(orZero(number(n, "fat_100g"))),
                number(n, "fiber_100g") == null ? null : round1(number(n, "fiber_100g"))),
            false));
    }

    private <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (HttpClientErrorException.NotFound e) {
            throw new NotFound();
        } catch (RestClientException e) {
            throw new UnavailableException(e);
        }
    }

    private static String displayName(String italian, String any) {
        String name = italian != null && !italian.isBlank() ? italian : any;
        return name == null || name.isBlank() ? null : name.trim();
    }

    /** Le marche arrivano come "Barilla, Mulino Bianco" o come elenco con prefisso "xx:". */
    private static String brands(Object raw) {
        List<String> list = raw instanceof List<?> l ? l.stream().map(String::valueOf).toList()
            : raw == null ? List.of() : Arrays.asList(String.valueOf(raw).split(","));
        String joined = list.stream()
            .map(b -> b.replaceFirst("^[a-z]{2}:", "").trim())
            .filter(b -> !b.isEmpty())
            .distinct()
            .limit(2)
            .collect(Collectors.joining(", "));
        return joined.isEmpty() ? null : joined;
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }

    private static Double number(JsonNode node, String field) {
        JsonNode v = node.get(field);
        if (v == null || v.isNull()) return null;
        if (v.isNumber()) return v.asDouble();
        try {
            return Double.parseDouble(v.asText().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static double orZero(Double v) {
        return v == null || v < 0 ? 0 : v;
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchResponse(List<Hit> hits) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Hit(
        String code,
        @JsonProperty("product_name") String productName,
        @JsonProperty("product_name_it") String productNameIt,
        Object brands,
        @JsonProperty("serving_quantity") Double servingQuantity
    ) {}

    /** Servizio non raggiungibile o errore: la ricerca prosegue con gli alimenti di base. */
    public static class UnavailableException extends RuntimeException {
        public UnavailableException(Throwable cause) {
            super("Open Food Facts unavailable", cause);
        }
    }

    private static class NotFound extends RuntimeException {}

    /** Cache LRU con scadenza; gli errori non vengono messi in cache. */
    private class Cache<V> {
        private record Timed<V>(V value, Instant at) {}

        private final Map<String, Timed<V>> map = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Timed<V>> eldest) {
                return size() > CACHE_SIZE;
            }
        };

        V get(String key, Supplier<V> loader) {
            Instant now = clock.instant();
            synchronized (map) {
                Timed<V> hit = map.get(key);
                if (hit != null && hit.at().plus(CACHE_TTL).isAfter(now)) return hit.value();
            }
            V value = loader.get();
            synchronized (map) {
                map.put(key, new Timed<>(value, now));
            }
            return value;
        }
    }
}
