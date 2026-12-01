package com.sporidis.dituopsearch;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Serializable;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.jbibtex.BibTeXDatabase;
import org.jbibtex.BibTeXEntry;
import org.jbibtex.BibTeXParser;
import org.jbibtex.Key;
import org.jbibtex.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class Services implements Serializable {

    private static final Key KEY_BIBURL = new Key("biburl");

    public List<Publication> parsePublications(byte[] fileData) {
        List<Publication> publications = new ArrayList<>();

        try (Reader reader = new InputStreamReader(new ByteArrayInputStream(fileData), StandardCharsets.UTF_8)) {
            BibTeXParser bibtexParser = new BibTeXParser();
            BibTeXDatabase database = bibtexParser.parse(reader);

            for (BibTeXEntry entry : database.getEntries().values()) {
                publications.add(toPublication(entry));
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return publications;
    }

    private Publication toPublication(BibTeXEntry entry) {
        String citationKey = entry.getKey() != null ? entry.getKey().getValue() : "";
        String entryType = entry.getType() != null ? entry.getType().getValue().toLowerCase() : "";

        String rawAuthors = getFieldString(entry, BibTeXEntry.KEY_AUTHOR);
        List<String> authors = new ArrayList<>();
        if (rawAuthors != null && !rawAuthors.isBlank()) {
            authors = Arrays.stream(rawAuthors.split("\\s+and\\s+"))
                    .map(this::cleanLatex)
                    .filter(s -> !s.isEmpty())
                    .toList();
        }

        String title = cleanLatex(getFieldString(entry, BibTeXEntry.KEY_TITLE));

        String venue = getFieldString(entry, BibTeXEntry.KEY_BOOKTITLE);
        if (venue == null) venue = getFieldString(entry, BibTeXEntry.KEY_JOURNAL);
        if (venue == null) venue = getFieldString(entry, BibTeXEntry.KEY_SCHOOL);
        venue = cleanLatex(venue);

        Integer year = null;
        String rawYear = cleanLatex(getFieldString(entry, BibTeXEntry.KEY_YEAR));
        if (!rawYear.isEmpty()) {
            try {
                year = Integer.parseInt(rawYear.replaceAll("[^0-9]", ""));
            } catch (NumberFormatException ignored) {
            }
        }

        String doi = cleanLatex(getFieldString(entry, BibTeXEntry.KEY_DOI));
        String biburl = cleanLatex(getFieldString(entry, KEY_BIBURL));

        String id = !doi.isEmpty() ? doi.toLowerCase() : citationKey;

        return new Publication(id, citationKey, entryType, authors, title, venue, year, doi, biburl);
    }

    private String getFieldString(BibTeXEntry entry, Key key) {
        Value value = entry.getField(key);
        return value != null ? value.toUserString() : null;
    }

    private String cleanLatex(String text) {
        if (text == null) return "";

        String cleaned = text
                .replaceAll("\\s+", " ")
                .replace("\\_", "_")
                .replace("\\&", "&")
                .replace("\\(o\\)", "ο")
                .replace("\\'{o}", "ό")
                .replace("\\'o", "ό")
                .replace("\\(", "")
                .replace("\\)", "")
                .replace("$", "")
                .replace("{", "")
                .replace("}", "");

        cleaned = cleaned
                .replaceAll("\\\\(acute|')\\s*\\\\alpha", "ά")
                .replaceAll("\\\\(acute|')\\s*\\\\var?epsilon", "έ")
                .replaceAll("\\\\(acute|')\\s*\\\\eta", "ή")
                .replaceAll("\\\\(acute|')\\s*\\\\iota", "ί")
                .replaceAll("\\\\(acute|')\\s*o", "ό")
                .replaceAll("\\\\(acute|')\\s*\\\\upsilon", "ύ")
                .replaceAll("\\\\(acute|')\\s*\\\\omega", "ώ");

        String[][] greekMap = {
                {"\\varphi", "φ"}, {"\\varepsilon", "ε"}, {"\\vartheta", "θ"}, {"\\varpi", "π"}, {"\\varrho", "ρ"},{"\\varkappa", "κ"},
                {"\\texttheta", "θ"}, {"\\varsigma", "ς"}, {"\\upsilon", "υ"}, {"\\Upsilon", "Υ"},
                {"\\epsilon", "ε"}, {"\\Epsilon", "Ε"}, {"\\omicron", "ο"}, {"\\Omicron", "Ο"},
                {"\\lambda", "λ"}, {"\\Lambda", "Λ"}, {"\\alpha", "α"}, {"\\Alpha", "Α"},
                {"\\gamma", "γ"}, {"\\Gamma", "Γ"}, {"\\delta", "δ"}, {"\\Delta", "Δ"},
                {"\\theta", "θ"}, {"\\Theta", "Θ"}, {"\\kappa", "κ"}, {"\\Kappa", "Κ"},
                {"\\sigma", "σ"}, {"\\Sigma", "Σ"}, {"\\omega", "ω"}, {"\\Omega", "Ω"},
                {"\\beta", "β"}, {"\\Beta", "Β"}, {"\\zeta", "ζ"}, {"\\Zeta", "Ζ"},
                {"\\iota", "ι"}, {"\\Iota", "Ι"}, {"\\eta", "η"}, {"\\Eta", "Η"},
                {"\\rho", "ρ"}, {"\\Rho", "Ρ"}, {"\\tau", "τ"}, {"\\Tau", "Τ"},
                {"\\phi", "φ"}, {"\\Phi", "Φ"}, {"\\chi", "χ"}, {"\\Chi", "Χ"},
                {"\\psi", "ψ"}, {"\\Psi", "Ψ"}, {"\\mu", "μ"}, {"\\Mu", "Μ"},
                {"\\nu", "ν"}, {"\\Nu", "Ν"}, {"\\xi", "ξ"}, {"\\Xi", "Ξ"},
                {"\\pi", "π"}, {"\\Pi", "Π"}
        };

        for (String[] pair : greekMap) {
            cleaned = cleaned.replace(pair[0], pair[1]);
        }

        return cleaned.trim();
    }

    public List<Publication> fetchFromOnline(String input, int maxHits) throws IOException, InterruptedException {
        if (input == null || input.isBlank()) {
            return List.of();
        }

        String trimmed = input.trim();
        boolean isUrl = trimmed.startsWith("http://") || trimmed.startsWith("https://");
        int limit = maxHits > 0 ? maxHits : 30;

        String url = isUrl
                ? trimmed
                : "https://api.crossref.org/works?query=" + URLEncoder.encode(trimmed, StandardCharsets.UTF_8) + "&rows=" + limit;

        HttpClient httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "PULP-Search-Engine/1.0 (mailto:admin@sporidis.gr)")
                .header("Accept", isUrl ? "text/plain,*/*" : "application/json")
                .GET()
                .build();

        HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());

        if (response.statusCode() != 200) {
            throw new IOException("Ο server επέστρεψε HTTP " + response.statusCode() + " για: " + url);
        }

        return isUrl ? parsePublications(response.body()) : parseCrossrefJson(response.body());
    }

    private List<Publication> parseCrossrefJson(byte[] jsonData) throws IOException {
        List<Publication> publications = new ArrayList<>();
        ObjectMapper mapper = new ObjectMapper();
        JsonNode items = mapper.readTree(jsonData).path("message").path("items");

        if (!items.isArray()) {
            return publications;
        }

        for (JsonNode item : items) {
            String doi = item.path("DOI").asText("");
            String type = item.path("type").asText("article").toLowerCase();

            // Τίτλος (array στο Crossref)
            String title = "";
            JsonNode titleNode = item.path("title");
            if (titleNode.isArray() && !titleNode.isEmpty()) {
                title = titleNode.get(0).asText("").trim();
            }
            if (title.isEmpty()) continue;

            String venue = "";
            JsonNode containerNode = item.path("container-title");
            if (containerNode.isArray() && !containerNode.isEmpty()) {
                venue = containerNode.get(0).asText("").trim();
            }

            // Συγγραφείς
            List<String> authors = new ArrayList<>();
            JsonNode authorNode = item.path("author");
            if (authorNode.isArray()) {
                for (JsonNode a : authorNode) {
                    String given = a.path("given").asText("");
                    String family = a.path("family").asText("");
                    String fullName = (given + " " + family).trim();
                    if (!fullName.isEmpty()) authors.add(fullName);
                }
            }

            Integer year = null;
            JsonNode dateParts = item.path("published").path("date-parts");
            if (!dateParts.isArray() || dateParts.isEmpty()) {
                dateParts = item.path("issued").path("date-parts");
            }
            if (dateParts.isArray() && !dateParts.isEmpty() && dateParts.get(0).isArray() && !dateParts.get(0).isEmpty()) {
                year = dateParts.get(0).get(0).asInt();
            }

            String url = item.path("URL").asText("");
            String id = !doi.isEmpty() ? doi.toLowerCase() : "CROSSREF:" + title.hashCode();

            publications.add(new Publication(id, id, type, authors, title, venue, year, doi, url));
        }

        return publications;
    }
}