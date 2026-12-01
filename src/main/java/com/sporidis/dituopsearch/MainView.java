package com.sporidis.dituopsearch;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.vaadin.flow.component.Html;
import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.details.Details;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Footer;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.InMemoryUploadHandler;
import com.vaadin.flow.server.streams.UploadHandler;

@Route("")
public class MainView extends VerticalLayout {

    private final ElasticsearchService esService;
    private final Grid<SearchHitResult> grid = new Grid<>(SearchHitResult.class, false);

    private final TextField generalQuery = new TextField("Γενική Αναζήτηση");
    private final TextField titleField = new TextField("Τίτλος (Title)");
    private final TextField authorsField = new TextField("Συγγραφείς (Authors)");
    private final TextField venueField = new TextField("Συνέδριο / Περιοδικό (Venue)");
    private final TextField doiField = new TextField("DOI (Ακριβές)");
    private final TextField biburlField = new TextField("BibURL");

    private final Select<ElasticsearchService.YearCondition> yearCondition = new Select<>();
    private final IntegerField yearField = new IntegerField("Έτος");
    private final IntegerField topKField = new IntegerField("Top-K");
    private Details advancedDetails;
    private final Span resultsInfo = new Span();

    public MainView(Services bibService, ElasticsearchService esService) {
        this.esService = esService;
        setSizeFull();
        setPadding(true);
        setSpacing(true);

        H2 header = new H2("PULP — Publication Lookup Platform");

        InMemoryUploadHandler uploadHandler = UploadHandler.inMemory((metadata, data) -> {
            List<Publication> pubs = bibService.parsePublications(data);
            try {
                int count = esService.indexPublications(pubs);
                showSuccess("Ευρετηριάστηκαν " + count + " δημοσιεύσεις από " + metadata.fileName());
                runSearch();
            } catch (IOException ex) {
                showError("Σφάλμα ευρετηρίασης: " + ex.getMessage());
            }
        });

        Upload upload = new Upload();
        upload.setUploadHandler(uploadHandler);
        upload.setAcceptedFileTypes(".bib");
        upload.setDropLabel(new Span("Σύρετε εδώ ένα αρχείο .bib για εισαγωγή/ενημέρωση"));

        Button deleteSelectedBtn = new Button("Διαγραφή Επιλεγμένων", e -> deleteSelected());
        deleteSelectedBtn.addThemeVariants(ButtonVariant.LUMO_ERROR);

        HorizontalLayout toolbar = new HorizontalLayout(upload, deleteSelectedBtn);
        toolbar.setWidthFull();
        toolbar.setAlignItems(Alignment.CENTER);
        toolbar.expand(upload);

        TextField dblpInput = new TextField();
        dblpInput.setPlaceholder("DBLP: Όνομα συγγραφέα (π.χ. Tryfonopoulos) ή URL (https://dblp.org/...)");
        dblpInput.setClearButtonVisible(true);
        dblpInput.setWidthFull();

        IntegerField dblpLimit = new IntegerField();
        dblpLimit.setValue(30);
        dblpLimit.setMin(1);
        dblpLimit.setMax(200);
        dblpLimit.setWidth("90px");
        dblpLimit.setTooltipText("Μέγιστος αριθμός δημοσιεύσεων από αναζήτηση DBLP");

        Button dblpImportBtn = new Button("Εισαγωγή από DBLP", e -> {
            String query = dblpInput.getValue();
            if (query == null || query.isBlank()) {
                Notification.show("Δώστε όνομα συγγραφέα ή DBLP URL.");
                return;
            }
            try {
                int limit = dblpLimit.getValue() != null ? dblpLimit.getValue() : 30;
                List<Publication> pubs = bibService.fetchFromOnline(query, limit);
                if (pubs.isEmpty()) {
                    Notification.show("Δεν βρέθηκαν δημοσιεύσεις στο DBLP για: " + query);
                    return;
                }
                int count = esService.indexPublications(pubs);
                showSuccess("Εισήχθησαν " + count + " δημοσιεύσεις από το DBLP!");
                dblpInput.clear();
                runSearch();
            } catch (Exception ex) {
                showError("Σφάλμα DBLP: " + ex.getMessage());
            }
        });
        dblpImportBtn.addThemeVariants(ButtonVariant.LUMO_SUCCESS);

        HorizontalLayout dblpBar = new HorizontalLayout(dblpInput, dblpLimit, dblpImportBtn);
        dblpBar.setWidthFull();
        dblpBar.setAlignItems(Alignment.CENTER);
        dblpBar.expand(dblpInput);

        Details dblpDetails = new Details("Αυτόματη Εισαγωγή από Online / URL (Bonus)", dblpBar);
        dblpDetails.setWidthFull();

        generalQuery.setPlaceholder("π.χ. (5G OR LTE) AND NOT UAV, ή \"spectral estimation\"");
        generalQuery.setClearButtonVisible(true);
        generalQuery.setWidthFull();

        topKField.setValue(20);
        topKField.setMin(1);
        topKField.setMax(500);
        topKField.setStepButtonsVisible(true);
        topKField.setWidth("120px");

        Button searchBtn = new Button("Αναζήτηση", e -> runSearch());
        searchBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        searchBtn.addClickShortcut(Key.ENTER);

        Button clearBtn = new Button("Καθαρισμός", e -> {
        clearFilters();
        advancedDetails.setOpened(false);
        runSearch();
        });

        HorizontalLayout searchBar = new HorizontalLayout(generalQuery, topKField, searchBtn, clearBtn);
        searchBar.setWidthFull();
        searchBar.setAlignItems(Alignment.BASELINE);
        searchBar.expand(generalQuery);

        HorizontalLayout examplesBar = createExamplesBar();

        yearCondition.setLabel("Συνθήκη Έτους");
        yearCondition.setItems(ElasticsearchService.YearCondition.values());
        yearCondition.setItemLabelGenerator(c -> switch (c) {
            case EXACT -> "Ακριβώς (=)";
            case BEFORE -> "Πριν από (<)";
            case AFTER -> "Μετά από (>)";
        });
        yearCondition.setValue(ElasticsearchService.YearCondition.EXACT);

        yearField.setPlaceholder("π.χ. 2016");
        yearField.setClearButtonVisible(true);

        FormLayout advancedForm = new FormLayout(
                titleField, authorsField, venueField,
                doiField, biburlField,
                new HorizontalLayout(yearCondition, yearField)
        );
        advancedForm.setResponsiveSteps(
                new FormLayout.ResponsiveStep("0", 1),
                new FormLayout.ResponsiveStep("600px", 3)
        );
        advancedDetails = new Details("Σύνθετα Φίλτρα ανά Πεδίο", advancedForm);
        advancedDetails.setWidthFull();

        resultsInfo.getStyle().set("font-size", "0.9em").set("color", "var(--lumo-secondary-text-color)");

        configureGrid();


        Footer footer = new Footer(new Span(
                "PULP — Ανάκτηση και Εξόρυξη Πληροφοριών | Κωνσταντίνος Σπορίδης (ΑΜ: 2022201900215) — Τμήμα Πληροφορικής & Τηλεπικοινωνιών, Πανεπιστήμιο Πελοποννήσου"
        ));
        footer.getStyle()
                .set("width", "100%")
                .set("text-align", "center")
                .set("font-size", "0.8em")
                .set("color", "var(--lumo-secondary-text-color)")
                .set("padding-top", "8px")
                .set("border-top", "1px solid var(--lumo-contrast-10pct)");

        add(header, toolbar, dblpDetails, searchBar, examplesBar, advancedDetails, resultsInfo, grid, footer);

        runSearch();
    }

    private HorizontalLayout createExamplesBar() {
        Span label = new Span("Παραδεsίγματα:");
        label.getStyle().set("font-size", "0.85em").set("color", "var(--lumo-secondary-text-color)");

        Button ex1 = createExampleBtn("Boolean: (5G OR LTE) AND NOT UAV", () -> {
            clearFilters();
            generalQuery.setValue("(5G OR LTE) AND NOT UAV");
            runSearch();
        });
        Button ex2 = createExampleBtn("Φράση: \"spectral estimation\"", () -> {
            clearFilters();
            generalQuery.setValue("\"spectral estimation\"");
            runSearch();
        });
        Button ex3 = createExampleBtn("Σύνθετο: machine learning πριν το 2016", () -> {
            clearFilters();
            titleField.setValue("machine learning");
            yearCondition.setValue(ElasticsearchService.YearCondition.BEFORE);
            yearField.setValue(2016);
            advancedDetails.setOpened(true);
            runSearch();
        });

        HorizontalLayout bar = new HorizontalLayout(label, ex1, ex2, ex3);
        bar.setAlignItems(Alignment.CENTER);
        return bar;
    }

    private Button createExampleBtn(String text, Runnable action) {
        Button btn = new Button(text, e -> action.run());
        btn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
        return btn;
    }

    private void configureGrid() {
        grid.setSelectionMode(Grid.SelectionMode.MULTI);
        grid.setSizeFull();

        grid.addColumn(hit -> String.format("%.2f", hit.score()))
                .setHeader("Score").setWidth("80px").setFlexGrow(0);

        grid.addColumn(hit -> hit.publication().getYear())
                .setHeader("Έτος").setWidth("80px").setFlexGrow(0).setSortable(true);

        grid.addColumn(hit -> hit.publication().getTitle())
                .setHeader("Τίτλος").setFlexGrow(2).setResizable(true);

        grid.addColumn(hit -> hit.publication().getAuthorsAsString())
                .setHeader("Συγγραφείς").setFlexGrow(1).setResizable(true);

        grid.addComponentColumn(hit -> {
            String html = (hit.snippet() != null && !hit.snippet().isBlank())
                    ? "<span>" + hit.snippet() + "</span>"
                    : "<span>—</span>";
            Html component = new Html(html);
            component.getElement().getStyle().set("font-size", "0.85em");
            return component;
        }).setHeader("Απόσπασμα").setFlexGrow(2).setResizable(true);

        grid.addComponentColumn(hit -> {
            Button viewBtn = new Button("Προβολή", e -> openDetailsDialog(hit.publication()));
            viewBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);

            Button similarBtn = new Button("Σχετικές", e -> runSimilarSearch(hit.publication()));
            similarBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_CONTRAST);

            return new HorizontalLayout(viewBtn, similarBtn);
        }).setHeader("Ενέργειες").setAutoWidth(true).setFlexGrow(0);
    }

   private void runSearch() {
        try {
            int k = topKField.getValue() != null ? topKField.getValue() : 20;
            SearchResult result = esService.search(
                    generalQuery.getValue(),
                    titleField.getValue(),
                    authorsField.getValue(),
                    venueField.getValue(),
                    doiField.getValue(),
                    biburlField.getValue(),
                    yearCondition.getValue(),
                    yearField.getValue(),
                    k
            );
            grid.setItems(result.hits());
            resultsInfo.setText("Εμφανίζονται " + result.hits().size() + " από " + result.totalHits() + " αποτελέσματα.");
        } catch (IOException ex) {
            showError("Σφάλμα αναζήτησης: " + ex.getMessage());
        }
    }

    private void runSimilarSearch(Publication pub) {
        try {
            int k = topKField.getValue() != null ? topKField.getValue() : 10;
            SearchResult similar = esService.findSimilar(pub, k);
            grid.setItems(similar.hits());
            resultsInfo.setText("Σχετικές δημοσιεύσεις: εμφανίζονται " + similar.hits().size() + " από " + similar.totalHits() + ".");
            showSuccess("Εμφάνιση top-" + similar.hits().size() + " σχετικών δημοσιεύσεων για: " + pub.getTitle());
        } catch (IOException ex) {
            showError("Σφάλμα εύρεσης σχετικών: " + ex.getMessage());
        }
    }

    private void deleteSelected() {
        Set<SearchHitResult> selected = grid.getSelectedItems();
        if (selected.isEmpty()) {
            Notification.show("Επιλέξτε τουλάχιστον μία δημοσίευση για διαγραφή.");
            return;
        }
        try {
            List<Publication> toDelete = selected.stream()
                    .map(SearchHitResult::publication)
                    .collect(Collectors.toList());
            esService.deletePublications(toDelete);
            showSuccess("Διαγράφηκαν " + toDelete.size() + " δημοσιεύσεις.");
            runSearch();
        } catch (IOException ex) {
            showError("Σφάλμα διαγραφής: " + ex.getMessage());
        }
    }

    private void openDetailsDialog(Publication pub) {
        Dialog dialog = new Dialog();
        dialog.setWidth("650px");

        VerticalLayout content = new VerticalLayout();
        content.add(new H3(pub.getTitle()));
        content.add(new Span("Τύπος: " + pub.getEntryType() + " | Έτος: " + pub.getYear()));
        content.add(new Span("Συγγραφείς: " + pub.getAuthorsAsString()));
        content.add(new Span("Συνέδριο / Περιοδικό: " + pub.getVenue()));
        content.add(new Span("Citation Key: " + pub.getCitationKey()));
        content.add(new Span("DOI: " + (pub.getDoi().isEmpty() ? "—" : pub.getDoi())));

        if (pub.getBiburl() != null && !pub.getBiburl().isBlank()) {
            Anchor link = new Anchor(pub.getBiburl(), pub.getBiburl());
            link.setTarget("_blank");
            content.add(new HorizontalLayout(new Span("DBLP URL: "), link));
        }

        Button similarBtn = new Button("Εύρεση Σχετικών (Top-K)", e -> {
            dialog.close();
            runSimilarSearch(pub);
        });
        similarBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        Button closeBtn = new Button("Κλείσιμο", e -> dialog.close());

        dialog.add(content);
        dialog.getFooter().add(similarBtn, closeBtn);
        dialog.open();
    }

    private void clearFilters() {
        generalQuery.clear();
        titleField.clear();
        authorsField.clear();
        venueField.clear();
        doiField.clear();
        biburlField.clear();
        yearField.clear();
        yearCondition.setValue(ElasticsearchService.YearCondition.EXACT);
    }

    private void showSuccess(String msg) {
        Notification n = Notification.show(msg, 3500, Notification.Position.BOTTOM_END);
        n.addThemeVariants(NotificationVariant.LUMO_SUCCESS);
    }

    private void showError(String msg) {
        Notification n = Notification.show(msg, 5000, Notification.Position.BOTTOM_END);
        n.addThemeVariants(NotificationVariant.LUMO_ERROR);
    }
}