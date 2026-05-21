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
                .header("User-Agent", "Mozilla/5.0 (compatible; RssCrawler/1.0)")
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .GET()
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Запрос прерван", e);
        }

        int statusCode = response.statusCode();
        if (statusCode != 200) {
            throw buildHttpException(statusCode, response);
        }

        String body = response.body();
        if (body == null || body.isBlank()) {
            throw new RssFetchException("Пустой ответ от сервера");
        }
        return body;
    }

    private static RssFetchException buildHttpException(int statusCode, HttpResponse<String> response) {
        if (statusCode >= 300 && statusCode < 400) {
            String location = response.headers().firstValue("Location").orElse("(не указан)");
            return new RssFetchException(
                    "Редирект без обработки (HTTP " + statusCode + "), Location: " + location);
        }
        if (statusCode == 401 || statusCode == 403) {
            return new RssFetchException("Доступ запрещен (HTTP " + statusCode + ")");
        }
        if (statusCode == 404) {
            return new RssFetchException("Ресурс не найден (HTTP 404)");
        }
        if (statusCode == 429) {
            String retryAfter = response.headers().firstValue("Retry-After").orElse("не указан");
            return new RssFetchException(
                    "Слишком много запросов (HTTP 429), Retry-After: " + retryAfter);
        }
        if (statusCode >= 400 && statusCode < 500) {
            return new RssFetchException("Клиентская ошибка HTTP " + statusCode);
        }
        if (statusCode >= 500) {
            return new RssFetchException("Серверная ошибка HTTP " + statusCode);
        }
        return new RssFetchException("Некорректный HTTP-ответ: код " + statusCode);
    }
}
