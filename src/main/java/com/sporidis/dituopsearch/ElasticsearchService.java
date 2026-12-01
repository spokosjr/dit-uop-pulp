package com.sporidis.dituopsearch;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.Refresh;
import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import co.elastic.clients.elasticsearch._types.query_dsl.Operator;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.DeleteResponse;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.search.HighlightField;
import co.elastic.clients.elasticsearch.core.search.Hit;
import co.elastic.clients.util.NamedValue;
import jakarta.annotation.PostConstruct;

@Service
public class ElasticsearchService {

    public static final String INDEX_NAME = "pulp_publications";
    private final ElasticsearchClient client;

    public ElasticsearchService(ElasticsearchClient client) {
        this.client = client;
    }

    @PostConstruct
    public void ensureIndexExists() {
        try {
            boolean exists = client.indices().exists(e -> e.index(INDEX_NAME)).value();
            if (!exists) {
                createIndex();
            }
        } catch (IOException e) {
            throw new RuntimeException("Αποτυχία ελέγχου/δημιουργίας index στο Elasticsearch", e);
        }
    }

    private void createIndex() throws IOException {
        client.indices().create(c -> c
                .index(INDEX_NAME)
                .settings(s -> s
                        .analysis(a -> a
                                .analyzer("custom_folding", an -> an
                                        .custom(ca -> ca
                                                .tokenizer("standard")
                                                .filter("lowercase", "asciifolding")
                                        )
                                )
                        )
                )
                .mappings(m -> m
                        .properties("id", p -> p.keyword(k -> k))
                        .properties("citationKey", p -> p.keyword(k -> k))
                        .properties("entryType", p -> p.keyword(k -> k))
                        .properties("title", p -> p.text(t -> t.analyzer("english")))
                        .properties("venue", p -> p.text(t -> t.analyzer("custom_folding")))
                        .properties("authors", p -> p.text(t -> t.analyzer("custom_folding")))
                        .properties("year", p -> p.integer(i -> i))
                        .properties("doi", p -> p.keyword(k -> k))
                        .properties("biburl", p -> p.text(t -> t
                                .analyzer("standard")
                                .fields("keyword", f -> f.keyword(k -> k))
                        ))
                )
        );
    }

    /**
     * Εισαγωγή ή Ενημέρωση (Upsert) πολλών δημοσιεύσεων.
     * Επειδή χρησιμοποιούμε το pub.getId() (DOI ή citationKey), αν η δημοσίευση υπάρχει ήδη
     * το Elasticsearch την αντικαθιστά αυτόματα (update).
     */
    public int indexPublications(List<Publication> publications) throws IOException {
        if (publications == null || publications.isEmpty()) return 0;

        BulkRequest.Builder br = new BulkRequest.Builder().refresh(Refresh.True);

        for (Publication pub : publications) {
            br.operations(op -> op
                    .index(idx -> idx
                            .index(INDEX_NAME)
                            .id(pub.getId())
                            .document(pub)
                    )
            );
        }

        BulkResponse result = client.bulk(br.build());
        if (result.errors()) {
            throw new IOException("Σφάλμα κατά το bulk indexing ορισμένων δημοσιεύσεων.");
        }
        return publications.size();
    }

    /**
     * Διαγραφή μίας δημοσίευσης με βάση το ID της.
     */
    public boolean deletePublication(String id) throws IOException {
        DeleteResponse response = client.delete(d -> d
                .index(INDEX_NAME)
                .id(id)
                .refresh(Refresh.True)
        );
        return response.result().name().equalsIgnoreCase("Deleted");
    }

    /**
     * Μαζική διαγραφή επιλεγμένων δημοσιεύσεων (π.χ. από multi-select στο Vaadin Grid).
     */
    public void deletePublications(Collection<Publication> publications) throws IOException {
        if (publications == null || publications.isEmpty()) return;

        BulkRequest.Builder br = new BulkRequest.Builder().refresh(Refresh.True);
        for (Publication pub : publications) {
            br.operations(op -> op
                    .delete(d -> d
                            .index(INDEX_NAME)
                            .id(pub.getId())
                    )
            );
        }
        client.bulk(br.build());
    }
    public enum YearCondition {
        EXACT, BEFORE, AFTER
    }

    /**
     * Σύνθετη αναζήτηση με υποστήριξη:
     * - Boolean (AND, OR, NOT), Φράσεων ("..."), Vector Space / BM25 (μέσω query_string)
     * - Φίλτρων σε πολλαπλά πεδία ταυτόχρονα (title, authors, venue, doi, biburl)
     * - Φίλτρου έτους (πριν από / μετά από / ακριβώς)
     * - Highlighting (αποσπάσματα) & Top-K αποτελέσματα
     */
    public SearchResult search(
            String generalQuery,
            String titleQuery,
            String authorsQuery,
            String venueQuery,
            String doiQuery,
            String biburlQuery,
            YearCondition yearCondition,
            Integer year,
            int topK
    ) throws IOException {

        BoolQuery.Builder bool = new BoolQuery.Builder();
        boolean hasCriteria = false;

        if (generalQuery != null && !generalQuery.isBlank()) {
            hasCriteria = true;
            bool.must(m -> m.queryString(qs -> qs
                    .query(generalQuery)
                    .fields("title^2", "authors", "venue", "biburl") 
                    .defaultOperator(Operator.Or)
            ));
        }

        if (titleQuery != null && !titleQuery.isBlank()) {
            hasCriteria = true;
            bool.must(m -> m.queryString(qs -> qs.defaultField("title").query(titleQuery)));
        }
        if (authorsQuery != null && !authorsQuery.isBlank()) {
            hasCriteria = true;
            bool.must(m -> m.queryString(qs -> qs.defaultField("authors").query(authorsQuery)));
        }
        if (venueQuery != null && !venueQuery.isBlank()) {
            hasCriteria = true;
            bool.must(m -> m.queryString(qs -> qs.defaultField("venue").query(venueQuery)));
        }
        if (biburlQuery != null && !biburlQuery.isBlank()) {
            hasCriteria = true;
            bool.must(m -> m.queryString(qs -> qs.defaultField("biburl").query(biburlQuery)));
        }
        if (doiQuery != null && !doiQuery.isBlank()) {
            hasCriteria = true;
            bool.filter(f -> f.term(t -> t.field("doi").value(doiQuery.trim())));
        }

        if (year != null && yearCondition != null) {
            hasCriteria = true;
            switch (yearCondition) {
                case EXACT -> bool.filter(f -> f.term(t -> t.field("year").value(year)));
                case BEFORE -> bool.filter(f -> f.range(r -> r.number(n -> n.field("year").lt((double) year))));
                case AFTER -> bool.filter(f -> f.range(r -> r.number(n -> n.field("year").gt((double) year))));
            }
        }

        final boolean matchAll = !hasCriteria;

        SearchResponse<Publication> response = client.search(s -> s
                        .index(INDEX_NAME)
                        .size(topK > 0 ? topK : 10)
                        .query(q -> matchAll ? q.matchAll(m -> m) : q.bool(bool.build()))
                        .highlight(h -> h
        .preTags("<mark>")
        .postTags("</mark>")
        .fields(
                NamedValue.of("title", HighlightField.of(f -> f)),
                NamedValue.of("authors", HighlightField.of(f -> f)),
                NamedValue.of("venue", HighlightField.of(f -> f)),
                NamedValue.of("biburl", HighlightField.of(f -> f))
        )
),
                Publication.class
        );

        return mapHits(response);
    }

    /**
     * Εύρεση top-K πιο συναφών δημοσιεύσεων με βάση title και venue (booktitle/journal).
     */
    public SearchResult findSimilar(Publication pub, int topK) throws IOException {
        SearchResponse<Publication> response = client.search(s -> s
                        .index(INDEX_NAME)
                        .size(topK > 0 ? topK : 5)
                        .query(q -> q.moreLikeThis(mlt -> mlt
                                .fields("title", "venue")
                                .like(l -> l.document(d -> d.index(INDEX_NAME).id(pub.getId())))
                                .minTermFreq(1)
                                .minDocFreq(1)
                        )),
                Publication.class
        );

        return mapHits(response);
    }

    /**
     * Μετατροπή των Elasticsearch Hits σε λίστα SearchHitResult με score & snippet.
     */
    private SearchResult mapHits(SearchResponse<Publication> response) {
        List<SearchHitResult> results = new ArrayList<>();
        long total = response.hits().total() != null ? response.hits().total().value() : 0;

        for (Hit<Publication> hit : response.hits().hits()) {
            Publication pub = hit.source();
            if (pub == null) continue;

            double score = hit.score() != null ? hit.score() : 0.0;

            StringBuilder snippet = new StringBuilder();
            Map<String, List<String>> highlights = hit.highlight();
            if (highlights != null && !highlights.isEmpty()) {
                highlights.forEach((field, fragments) -> {
                    if (!snippet.isEmpty()) snippet.append(" ... ");
                    snippet.append("<b>").append(field).append(":</b> ")
                           .append(String.join(" ... ", fragments));
                });
            }

            results.add(new SearchHitResult(pub, score, snippet.toString()));
        }

        return new SearchResult(results, total);
    }
}