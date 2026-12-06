# Differenztest eNoVA 2900003

Hält die Antworten eines beliebigen Systems auf synthetische Ersuchen um Sachentscheidung
gegen ein festes Soll und gegen die Münchner CLI (`eNoVA-editor-cli … --json`). München
dient dabei als zweite Meinung, nicht als Wahrheit: Das Soll steht in den Fällen, bekannte
Münchner Lücken je geprüftem Stand in [`bekannte-luecken/`](bekannte-luecken/).

Nur Python-Standardbibliothek (3.10+). `lxml` wird nur für die optionale Schemaprüfung mit
`--xsd` gebraucht, `jsonschema` nur für einen Test.

## Ablauf

```sh
cd differenztest

# 1. Münchner CLI beantwortet alle Fälle (aus den Quellen gebaut; alternativ den Pfad
#    zu eNoVA-editor-cli.sh oder .cmd einer Distribution angeben)
python3 -m enova_diff muenchen --cli ./cli-aus-quellen.sh --ausgabe ergebnisse/muenchen

# 2. Eigenes System liest faelle/<Fall>/ersuchen.xml und auswahl.json und schreibt
#    ergebnisse/portal/<Fall>/ergebnis.json (+ antwort.xml), siehe VERTRAG.md

# 3. Vergleich: beide Seiten gegen Soll und gegeneinander
python3 -m enova_diff vergleich portal=ergebnisse/portal muenchen=ergebnisse/muenchen \
    --xsd /pfad/zu/xjustiz_2900_dabag_3_3.xsd \
    --bericht ergebnisse/bericht.md --json ergebnisse/bericht.json
```

Ohne `--modus` gilt `basis`. Rückgabewert des Vergleichs: 0 ohne neue Abweichung, 1 bei neuer Abweichung, 2 bei
Vertragsverletzung. Damit lässt er sich direkt in eine Pipeline hängen.

Eine Seite allein gegen das Soll: `python3 -m enova_diff vergleich muenchen=ergebnisse/muenchen`.

Selbstprobe der Normalisierung: Zwei Münchner Läufe mit verschiedenen Nachrichten-IDs und
Zeitpunkten müssen ohne Fachunterschied vergleichen.

```sh
python3 -m enova_diff muenchen --cli ./cli-aus-quellen.sh --ausgabe ergebnisse/m2
python3 -m enova_diff vergleich muenchen=ergebnisse/muenchen muenchen=ergebnisse/m2
```

## Fälle

| Fall | Inhalt | Soll |
|---|---|---|
| T1_018_001 | 018, Entscheidung 001 | angenommen |
| T2_018_003 | 018, Entscheidung 003 | angenommen |
| T3_mehrfrage | 001, 004, 018 mit 003, 005, 001 | angenommen, Reihenfolge wie Ersuchen |
| T4_018_doppelt | zweimal 018 (Flurstück 12/1 und 12/2) mit 001 und 003 | angenommen, je Frage zugeordnet |
| T5_mehrere_adressaten | zusätzlicher Erwerber und sonstiger Vertreter | angenommen |
| F1_ohne_urkunde | ohne `datenDerUrkunde` | `DOCUMENT_MISSING` |
| F2_teilantwort_fehlt | Mischfall, Frage 2 unbeantwortet | `ANSWER_MISSING` |
| F3_teilantwort_falsch_zugeordnet | Mischfall, Position 3 nennt 004 statt 018 | `ANSWER_MISMATCH` |
| F4_entscheidung_unzulaessig | 018 mit 005 | `DECISION_NOT_ALLOWED` |
| F5_keine_antwort | keine Entscheidung | `ANSWER_MISSING` |
| F6_rollennummer_doppelt | Erwerber und Veräußerer mit Rollennummer 3 | `ADDRESSEE_AMBIGUOUS` |
| F7_adressat_unbekannt | Adressat Rollennummer 9 (gibt es nicht) | `ADDRESSEE_UNKNOWN` |
| T6_teilentscheidung | 004 je Grundstück (1: 005, 2: 031), dazu 018 mit 001; fiktive Namen und Anschriften | angenommen, eine Sachentscheidung je Grundstück |
| F8_teilentscheidung_unvollstaendig | 004 nur für Grundstück 1 entschieden | `PARCEL_SCOPE_INVALID` |

Die Fälle sind Abwandlungen des öffentlichen Demo-Ersuchens in `demo-output/` und werden mit
`python3 -m enova_diff faelle` deterministisch neu erzeugt. Ein Test stellt sicher, dass die
eingecheckten Fälle zum Generator passen. Bis auf F1 sind alle Ersuchen gegen XJustiz 3.6.2
mit DABAG 3.3 schemagültig. Ein 4.1.0-Fall fehlt bewusst, weil kein 4.1.0-Schema verfügbar
war und ein nur umetikettiertes 3.6.2-Dokument nichts belegt.

## Zwei Stände, zwei Modi

| Ziel-Branch | Modus | Bekannte Lücken | Ergebnis (6. Dezember 2026) |
|---|---|---|---|
| `refactor/javafx-free-core` (06e7423) | `basis` | `bekannte-luecken/refactor-javafx-free-core.json` | 9 OK, 5 bekannt: F1, F6, F7, T6, F8 |
| `feature/portal-gaps` (90c78be) | `erweitert` | `bekannte-luecken/feature-portal-gaps.json` | 13 OK, 1 bekannt: F7 |

Der Modus `erweitert` übergibt die Position je Frage (`--decision 2:018=003`), Nachrichten-ID und
Zeitpunkt aus `auswahl.json` und prüft blockierend (`--strict --profile --schema`). Er braucht
`--schema` mit dem XSD 3.6.2. Feste Fehlercodes der CLI werden auf Vertragscodes abgebildet
(z. B. `ROLE_NUMBER_DUPLICATE` → `ADDRESSEE_AMBIGUOUS`), der Originalcode bleibt in `sourceCode`.

```sh
ENOVA_REPO=/pfad/zum/klon-von-feature-portal-gaps \
python3 -m enova_diff muenchen --cli ./cli-aus-quellen.sh --modus erweitert \
    --schema /pfad/zu/xjustiz_2900_dabag_3_3.xsd --ausgabe ergebnisse/gaps
python3 -m enova_diff vergleich muenchen=ergebnisse/gaps \
    --bekannt bekannte-luecken/feature-portal-gaps.json
```

Die verbleibende Lücke F7 ist die Adressatenauswahl: Keine der beiden CLI-Varianten nimmt
Adressaten entgegen. Der Workflow `.github/workflows/differenztest.yml` prüft beide Stände bei
jedem Push auf diesen Branch.

## Tests

```sh
python3 -m unittest discover -s tests
```

Die Tests brauchen kein Java: Der Adapter wird gegen eine Ersatz-CLI geprüft.

## Grenzen

- Im Modus `basis` kann die CLI Nachrichten-ID und Zeitpunkt nicht übernehmen, in keinem Modus
  Adressaten. Der Adapter vermerkt das unter `notes`; Nachrichten-ID und Zeitpunkt prüft der Vergleich nur auf Form.
- Im Modus `basis` werden Fehler über ihre deutschen Meldungstexte auf Befundcodes abgebildet
  (`enova_diff/muenchen.py`, `FEHLERTEXTE`), weil diese CLI keine Fehlercodes ausgibt.
- Anlagen, PDF und Hash-Bindung sind nicht Teil des Vertrags, weil München sie nicht kennt.
