# Vertrag `enova-difftest/1`: wie ein System seine Antworten einspeist

Der Differenztest vergleicht Ergebnisordner. Jedes System, das mitmachen will (die
Münchner CLI über den mitgelieferten Adapter, ein eigenes Fachverfahren, ein Portal),
liest dieselben Fälle und schreibt je Fall ein Ergebnis in derselben Form. Der
Vergleich kennt nur diese Dateien, nicht das System dahinter.

## 1. Eingabe: `faelle/<Fall-ID>/`

| Datei | Inhalt |
|---|---|
| `ersuchen.xml` | Synthetisches Ersuchen, Nachricht 2900003, XJustiz 3.6.2. Absichtlich schemawidrig ist nur `F1_ohne_urkunde`. |
| `auswahl.json` | Was beantwortet werden soll (unten). Das System entscheidet nichts selbst, es setzt diese Auswahl um. |
| `soll.json` | Erwartetes Ergebnis. Nur für den Vergleich, das System liest es nicht. |

`faelle/faelle.json` listet alle Fälle mit Soll und erklärt die Befundcodes.

### `auswahl.json`

```json
{
  "contract": "enova-difftest/1",
  "case": "T3_mehrfrage",
  "fileNumber": "AZ-SYN-T3",
  "caseworker": "Bürgermeister",
  "messageId": "…UUID für die eigeneNachrichtenID der Antwort…",
  "createdAt": "2026-12-06T12:00:00+01:00",
  "decisions": [
    { "requestIndex": 1, "requestCode": "001", "decisionCode": "003" },
    { "requestIndex": 2, "requestCode": "004", "decisionCode": "005" },
    { "requestIndex": 3, "requestCode": "018", "decisionCode": "001", "addressees": [3, 4] }
  ]
}
```

- `requestIndex` ist die Position der Frage im Ersuchen, ab 1. Sie ist führend.
  `requestCode` ist nur zur Kontrolle dabei: Passt er nicht zur Frage an dieser
  Position, ist das ein Befund (`ANSWER_MISMATCH`), keine Umdeutung.
- `parcels` (optional) macht eine Entscheidung zur Teilentscheidung: Sie gilt nur für die
  genannten Grundstücke, gezählt als `beschreibungDesBetroffenenRechts` in der Reihenfolge des
  Ersuchens, ab 1. Mehrere Einträge mit derselben `requestIndex` beantworten dieselbe Frage je
  Grundstück; zusammen müssen sie jedes Grundstück genau einmal abdecken, sonst
  `PARCEL_SCOPE_INVALID`. XJustiz 3.6.2 hat keinen Verweis von einer Sachentscheidung auf ein
  Grundstück: Die Antwort enthält je Eintrag eine eigene Sachentscheidung, und ihr
  `hinweise_sonstige` nennt die Grundstücke in der Form `gilt für Grundstück 1: …` (auch
  `Gilt für: Grundstück 1: …`). Fehlt das Feld, gilt die Entscheidung für alle Grundstücke.
- `addressees` (optional) sind Rollennummern aus dem Ersuchen. Fehlt das Feld, gilt
  die Adressatenregel des Systems. Zum Vergleich mit München: alle Rollen mit den
  Codes 057, 072, 088 und 168.
- `messageId` und `createdAt` soll ein System übernehmen, wenn es kann. Der
  Vergleich prüft diese Felder nur auf Form (UUID, ISO-Zeitpunkt), nicht auf Gleichheit.
- `caseworker` ist der Name aus der Münchner `caseworkers.xml` und für andere Systeme frei.

## 2. Ausgabe: `<Ergebnisordner>/<Fall-ID>/`

| Datei | Pflicht |
|---|---|
| `ergebnis.json` | immer |
| `antwort.xml` (Name frei, steht in `answerFile`) | nur bei `ACCEPTED` |

### `ergebnis.json`

```json
{
  "contract": "enova-difftest/1",
  "case": "F2_teilantwort_fehlt",
  "producer": { "name": "beliebig", "version": "beliebig" },
  "status": "REJECTED",
  "answerFile": null,
  "findings": [
    { "code": "ANSWER_MISSING", "requestIndex": 2, "message": "Für Frage 2 (004) fehlt eine Entscheidung." }
  ],
  "notes": []
}
```

| Feld | Regel |
|---|---|
| `contract` | genau `enova-difftest/1` |
| `case` | Fall-ID, gleich dem Ordnernamen |
| `status` | `ACCEPTED` (Antwort erzeugt), `REJECTED` (fachlich abgelehnt, keine Antwort), `ERROR` (technischer Fehler) |
| `answerFile` | relativer Pfad der Antwort, Pflicht bei `ACCEPTED`, sonst `null` |
| `findings` | bei `REJECTED` mindestens ein Befund mit `code` aus der Liste unten; `requestIndex`, `message` und `sourceCode` (eigener Code des Systems, falls abgebildet) sind frei |
| `notes` | freie Hinweise, erscheinen im Bericht |
| `producer` | frei, erscheint nicht im Vergleich |

Das JSON-Schema dazu liegt in [`schema/ergebnis.schema.json`](schema/ergebnis.schema.json).
Unbekannte Felder werden ignoriert. Ein Ergebnis, das den Vertrag verletzt, bricht den
Vergleich mit Rückgabewert 2 ab, statt still falsch zu zählen.

### Befundcodes

| Code | Bedeutung |
|---|---|
| `DOCUMENT_MISSING` | Im Ersuchen fehlen die Urkundendaten. |
| `ANSWER_MISSING` | Mindestens eine Frage hat keine Entscheidung. |
| `ANSWER_MISMATCH` | Eine Entscheidung nennt einen anderen Fragecode als die Frage an ihrer Position. |
| `ANSWER_DUPLICATE` | Dieselbe Frage ist mehrfach beantwortet. |
| `REQUEST_INDEX_UNKNOWN` | Eine Entscheidung nennt eine Position, die es im Ersuchen nicht gibt. |
| `DECISION_NOT_ALLOWED` | Die Entscheidung ist für den Fragecode nicht zulässig. |
| `ADDRESSEE_AMBIGUOUS` | Eine Rollennummer ist im Ersuchen mehrfach vergeben. |
| `ADDRESSEE_UNKNOWN` | Eine Adressatenreferenz zeigt auf keine vorhandene Rolle. |
| `SCHEMA_INVALID` | Die Antwort verletzt das XJustiz-Schema. |
| `REQUEST_REPEATED` | Nur München: Fragecode mehrfach, Zuordnung je Frage nicht möglich. |
| `VERSION_UNSUPPORTED` | Nur München: XJustiz-Version nicht unterstützt. |
| `PARCEL_SCOPE_INVALID` | Die Teilentscheidungen zu einer Frage decken die Grundstücke nicht genau einmal ab (fehlend, doppelt, unbekannt oder neben einer Entscheidung für alle). |
| `REQUEST_UNSUPPORTED` | Das System kennt die Ersuchensart nicht (für sie sind keine Entscheidungen hinterlegt). |
| `OTHER` | Ablehnung ohne passenden Code; `message` sagt mehr. |

## 3. Was verglichen wird

Aus jeder `antwort.xml` bildet der Test eine Fachprojektion
([`enova_diff/projektion.py`](enova_diff/projektion.py)).

**Muss gleich sein** (Unterschied = Abweichung):

- Nachrichtentyp und `xjustizVersion`
- Bezug: `fremdeNachrichtenID` (muss die `eigeneNachrichtenID` des Ersuchens sein) und Aktenzeichen des Empfängers
- `verfahrensnummer`, Urkunde (`urNr`, `urkundsdatum`)
- Entscheidungen in Reihenfolge: Code, `listVersionID`, Adressaten und Grundstücke. Adressaten werden über die
  Rollennummer zu Rollencode und Name aufgelöst, damit eine andere Nummerierung nicht als Unterschied zählt.
  Die Grundstücke einer Teilentscheidung sind die Nummern hinter „gilt für“ im Hinweis (`Grundstück N:`);
  ohne solche Angabe gilt die Entscheidung für alle. Gegen das Soll werden sie mit `parcels` der Auswahl verglichen.
- betroffene Flurstücke (Gemarkung, Zähler, Nenner)

**Nur berichtet:** Beteiligte insgesamt (München ergänzt etwa die Sachbearbeitung als Rolle 212),
Hinweistexte je Entscheidung, eigenes Aktenzeichen.

**Nur auf Form geprüft:** `eigeneNachrichtenID` (UUID), `erstellungszeitpunkt` (ISO 8601),
Auflösbarkeit und Eindeutigkeit jeder Adressatenreferenz.

**Ignoriert:** Kommentare, Leerraum, Namensraumpräfixe, Herstellerinformation,
Absender- und Instanzbehörde (aus der Konfiguration des jeweiligen Systems), Schriftgutobjekte.

Mit `--xsd` wird jede Antwort zusätzlich gegen das XJustiz-Schema geprüft (braucht `lxml`).

## 4. Bewertung je Fall

| Bewertung | Wann |
|---|---|
| `OK` | Jede Seite entspricht dem Soll, und bei beiderseitiger Annahme sind die Fachdaten gleich. |
| `BEKANNT` | Eine Seite weicht vom Soll ab, aber genau dieses Verhalten (Fall, Seite, Status) steht in der Datei des geprüften Stands unter `bekannte-luecken/`. Ein `ERROR` ist nie bekannt. |
| `ABWEICHUNG` | alles andere, insbesondere jeder Fachunterschied bei beiderseitiger Annahme |

Der Vergleich endet mit 0, wenn es keine `ABWEICHUNG` gibt, sonst mit 1. Eine bekannte
Lücke, die sich wie das Soll verhält, wird im Bericht zum Entfernen gemeldet.

Bekannte Lücken gehören zu einem geprüften Stand. Je Stand gibt es eine Datei in
`bekannte-luecken/`, die mit `--bekannt` gewählt wird.

## 5. Versionierung

Neue optionale Felder ändern den Vertrag nicht. Eine Änderung an Pflichtfeldern, Statuswerten
oder der Bedeutung eines Befundcodes ergibt `enova-difftest/2`.
