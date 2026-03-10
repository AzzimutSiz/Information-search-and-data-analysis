package rsscrawler;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class RssFetcher {

    private static final int TIMEOUT_SECONDS = 15;
    private final HttpClient httpClient;

    public RssFetcher() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(TIMEOUT_SECONDS))
                .build();
    }
    public String fetch(String feedUrl) throws IOException, RssFetchException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(feedUrl))
                .timeout(Duration.ofSeconds(TIMEOUT_SECONDS))
                .GET()
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Запрос прерван", e);
        }

        if (response.statusCode() != 200) {
            throw new RssFetchException(
                    "Некорректный HTTP-ответ: код " + response.statusCode());
        }

        String body = response.body();
        if (body == null || body.isBlank()) {
            throw new RssFetchException("Пустой ответ от сервера");
        }
        return body;
    }
}
