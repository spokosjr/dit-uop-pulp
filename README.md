# PULP — Publication Lookup Platform

Διαδικτυακή μηχανή αναζήτησης και διαχείρισης επιστημονικών δημοσιεύσεων (BibTeX) με Spring Boot, Vaadin Flow και Elasticsearch.

Για αναλυτικές πληροφορίες, αρχιτεκτονική και παραδείγματα χρήσης, δείτε το [REPORT.md](./REPORT.md).

## Εκτέλεση (Docker Compose)

Προαπαιτούμενο: Εγκατεστημένο Docker Desktop (ή Docker Engine με Docker Compose).

```bash
git clone [https://github.com/spokosjr/dit-uop-pulp.git](https://github.com/spokosjr/dit-uop-pulp.git)
cd dit-uop-pulp
docker compose up --build -d
```

Μόλις ολοκληρωθεί η εκκίνηση, η εφαρμογή είναι διαθέσιμη στο http://localhost:8080.

Για τερματισμό:

```bash
docker compose down
```