package rsscrawler;

import co.elastic.clients.elasticsearch._types.analysis.Analyzer;
import co.elastic.clients.elasticsearch._types.analysis.CustomAnalyzer;
import co.elastic.clients.elasticsearch._types.mapping.TypeMapping;
import co.elastic.clients.elasticsearch.indices.CreateIndexRequest;
import co.elastic.clients.elasticsearch.indices.IndexSettings;
import co.elastic.clients.elasticsearch.indices.IndexSettingsAnalysis;

public final class RssArticlesIndexDefinition {

    public static final String DEFAULT_INDEX_NAME = "rss-articles";

    public static final String FIELD_ID = "id";
    public static final String FIELD_TITLE = "title";
    public static final String FIELD_PUBLISHED_AT = "publishedAt";
    public static final String FIELD_TEXT = "text";
    public static final String FIELD_LINK = "link";
    public static final String FIELD_AUTHOR = "author";
    public static final String FIELD_AUTHOR_KEYWORD_SUBFIELD = "keyword";
    public static final String ANALYZER_RUSSIAN = "ru_text";

    private RssArticlesIndexDefinition() {
    }

    public static CreateIndexRequest createIndexRequest(String indexName) {
        return CreateIndexRequest.of(builder -> builder
                .index(indexName)
                .settings(indexSettings())
                .mappings(documentMapping())
        );
    }

    private static IndexSettings indexSettings() {
        return IndexSettings.of(settings -> settings
                .numberOfShards("1")
                .numberOfReplicas("0")
                .analysis(russianAnalysis())
        );
    }

    private static IndexSettingsAnalysis russianAnalysis() {
        return IndexSettingsAnalysis.of(analysis -> analysis
                .analyzer(ANALYZER_RUSSIAN, Analyzer.of(analyzer -> analyzer
                        .custom(CustomAnalyzer.of(custom -> custom
                                .tokenizer("standard")
                                .filter("lowercase", "russian_stem")
                        ))
                ))
        );
    }

    private static TypeMapping documentMapping() {
        return TypeMapping.of(mapping -> mapping
                .properties(FIELD_ID, property -> property.keyword(keyword -> keyword))
                .properties(FIELD_TITLE, property -> property.text(text -> text
                        .analyzer(ANALYZER_RUSSIAN)
                        .searchAnalyzer(ANALYZER_RUSSIAN)
                ))
                .properties(FIELD_PUBLISHED_AT, property -> property.date(date -> date))
                .properties(FIELD_TEXT, property -> property.text(text -> text
                        .analyzer(ANALYZER_RUSSIAN)
                        .searchAnalyzer(ANALYZER_RUSSIAN)
                ))
                .properties(FIELD_LINK, property -> property.keyword(keyword -> keyword))
                .properties(FIELD_AUTHOR, property -> property.text(text -> text
                        .analyzer(ANALYZER_RUSSIAN)
                        .searchAnalyzer(ANALYZER_RUSSIAN)
                        .fields(FIELD_AUTHOR_KEYWORD_SUBFIELD, keywordField -> keywordField.keyword(keyword -> keyword))
                ))
        );
    }
}
