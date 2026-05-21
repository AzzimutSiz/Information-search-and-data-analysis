package rsscrawler;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;
import co.elastic.clients.elasticsearch.indices.CreateIndexRequest;
import co.elastic.clients.elasticsearch.indices.ElasticsearchIndicesClient;
import co.elastic.clients.transport.endpoints.BooleanResponse;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.transport.ElasticsearchTransport;
import co.elastic.clients.transport.rest_client.RestClientTransport;
import org.apache.http.HttpHost;
import org.elasticsearch.client.RestClient;

import java.io.IOException;
import java.net.URI;

public class ElasticsearchStorage implements AutoCloseable {

    public static final String DEFAULT_URL = "http://localhost:9200";

    private final ElasticsearchClient client;
    private final RestClient restClient;
    private final String indexName;
    private final String serverUrl;

    public ElasticsearchStorage() throws IOException {
        this.serverUrl = EnvSettings.get("ELASTICSEARCH_URL", DEFAULT_URL);
        this.indexName = EnvSettings.get(
                "ELASTICSEARCH_INDEX",
                RssArticlesIndexDefinition.DEFAULT_INDEX_NAME
        );
        HttpHost host = toHttpHost(serverUrl);
        this.restClient = RestClient.builder(host).build();
        ElasticsearchTransport transport = new RestClientTransport(restClient, new JacksonJsonpMapper());
        this.client = new ElasticsearchClient(transport);
        ensureIndex();
    }

    public String getServerUrl() {
        return serverUrl;
    }

    public String getIndexName() {
        return indexName;
    }

    public boolean documentExists(String documentId) throws IOException {
        if (documentId == null || documentId.isBlank()) {
            return false;
        }
        try {
            BooleanResponse response = client.exists(e -> e
                    .index(indexName)
                    .id(documentId.trim())
            );
            return response.value();
        } catch (ElasticsearchException e) {
            throw new IOException("Ошибка проверки документа в Elasticsearch: " + e.getMessage(), e);
        }
    }

    public void index(RssItem item) throws IOException {
        if (item.id() == null || item.id().isBlank()) {
            throw new IOException("Нельзя индексировать документ без id");
        }
        RssArticleDocument document = RssArticleDocument.fromItem(item);
        try {
            client.index(i -> i
                    .index(indexName)
                    .id(item.id())
                    .document(document)
            );
        } catch (ElasticsearchException e) {
            throw new IOException("Ошибка Elasticsearch: " + e.getMessage(), e);
        }
    }

    private void ensureIndex() throws IOException {
        ElasticsearchIndicesClient indices = client.indices();
        BooleanResponse exists = indices.exists(e -> e.index(indexName));
        if (exists.value()) {
            return;
        }

        CreateIndexRequest request = RssArticlesIndexDefinition.createIndexRequest(indexName);
        try {
            indices.create(request);
            System.out.println("Создан индекс Elasticsearch: " + indexName);
        } catch (ElasticsearchException e) {
            if (e.error() != null && "resource_already_exists_exception".equals(e.error().type())) {
                return;
            }
            throw new IOException("Не удалось создать индекс " + indexName + ": " + e.getMessage(), e);
        }
    }

    private static HttpHost toHttpHost(String url) throws IOException {
        URI uri = URI.create(url.trim());
        String scheme = uri.getScheme();
        if (scheme == null || scheme.isBlank()) {
            scheme = "http";
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IOException("Некорректный ELASTICSEARCH_URL: " + url);
        }
        int port = uri.getPort();
        if (port < 0) {
            port = "https".equalsIgnoreCase(scheme) ? 443 : 9200;
        }
        return new HttpHost(host, port, scheme);
    }

    @Override
    public void close() throws IOException {
        restClient.close();
    }
}
