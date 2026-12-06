The __eNoVA Editor__ can open files in the [XJustiz.enova. 2900003](https://xjustiz.justiz.de/Anwendungsfaelle/eNoVA/index.php) that were submitted via the [beBPo](https://de.wikipedia.org/wiki/Besonderes_elektronisches_Beh%C3%B6rdenpostfach) in a condensed, human-readable format. Furthermore, the case worker can enter their decision and thus create an XJustiz response file.

Starting in __January 2027__, municipalities in Germany are required to process preemptive right requests from notaries digitally in the _XJustiz.enova.2900003_ format.

The ongoing project steps can be seen at our kanban board: https://github.com/orgs/it-at-m/projects/36/ 

Further information and contact details at: https://enova-editor.oss.muenchen.de/

Installation instructions: https://enova-editor.oss.muenchen.de/installation-en.html

### Command line

Besides the window, the distribution contains `eNoVA-editor-cli` (`.cmd` on Windows, `.sh` on Linux). It uses the same configuration files and writes the same file names next to the input file, but never opens a browser and never asks.

```
eNoVA-editor-cli check  request.xml [--preview]
eNoVA-editor-cli answer request.xml --file-number "AZ 1/26" --caseworker "Name" --decision 011=019 [--omit 012] [--no-html]
eNoVA-editor-cli split  request.xml [--dry-run]
```

`check` lists the requests of a message with the decisions each one allows. `answer` needs one `--decision REQUEST=DECISION` per request of the message; a request that is deliberately left unanswered is named with `--omit`. With `--message-id UUID` and `--created-at 2026-12-06T12:00:00+01:00` the same input gives an answer file with the same bytes; the SHA-256 of the written file is printed. A message may contain the same request code twice; then give one `--decision` per occurrence in the order of the message, or better the position of the request as listed by `check`, for example `--decision 1:018=001 --decision 2:018=003` (and `--omit 3:011`). A decision can apply to single properties only (partial decision): `check` numbers the properties, and `--decision 004=005@1 --decision 004=031@2` (or with position `2:004=005@1`) answers request 004 per property. XJustiz has no reference from a decision to a property, so each partial decision is written as its own decision whose note names the properties; together they must cover every property exactly once. Rejections of such answers carry a fixed code (`ANSWER_MISSING`, `ANSWER_MISMATCH`, `ANSWER_DUPLICATE`, `REQUEST_INDEX_UNKNOWN`), in JSON as `error.code` with `error.requestIndex`. `--schema xjustiz_2900_dabag_3_3.xsd` checks message and answer against the XJustiz schema set (not shipped; included files are read next to the given file). `--strict` requires `--schema`; an answer is then only saved if the check passed without findings. `--profile` also checks rules the schema does not cover (document data present, unique role and participant numbers, valid role references); its findings carry a code such as `ROLE_NUMBER_DUPLICATE`. `--codelists` checks every code with `listVersionID` against the codelists in `codelists/` (version set up, code contained; `CODELIST_VERSION_UNKNOWN`, `CODELIST_CODE_UNKNOWN`); codes without a set-up codelist are not checked. With several checks, the result lists each one (schema, profile, codelists) on its own; in JSON under `"checks"`. `--attachment bescheid.pdf [--attachment-sha256 HEX]` adds a file as a further document to the answer (not copied; it belongs to the answer under its name). A wrong hash saves nothing; XJustiz has no hash field, so the document ID is derived from the file's SHA-256 and name. A name the answer already uses is rejected, and always `xjustiz_nachricht.xml` and `xjustiz_nachricht.xml.pkcs7`. Exit codes: 0 success, 1 failed (nothing saved), 2 wrong usage, 3 partially saved, 4 unexpected error.

With `--json` every command prints its result as one JSON object in a single line on standard output instead of the text, for example `{"command":"split","status":"ok","file":"…","dryRun":false,"flurstueckCount":3,"weitereRechteCount":5,"fileCount":4,"files":["…"]}`. Errors are reported the same way (`"status"` is `failed`, `partial` or `unexpected`, with `"error":{"message":…,"details":[{"label":…,"value":…}]}`); the exit codes stay as above. Characters outside ASCII are escaped (`\u00fc`), so the output does not depend on the console encoding. Only wrong usage (exit code 2) is still reported as text on standard error.

## German
Der __eNoVA-Editor__ kann Dateien im Format [XJustiz.enova.2900003](https://xjustiz.justiz.de/Anwendungsfaelle/eNoVA/index.php), die über das [beBPo](https://de.wikipedia.org/wiki/Besonderes_elektronisches_Beh%C3%B6rdenpostfach) übermittelt wurden, in einer menschenlesbaren Form verkürzt anzeigen. Weiterhin kann der Sachbearbeiter*in seine/ihre Entscheidung eintragen und so eine XJustiz-Antwortdatei erstellen.

Ab __Januar 2027__ sind die Kommunen in Deutschland verpflichtet Vorkaufsrechtsanfragen von den Notaren digital im Format _XJustiz.enova.2900003_ zu bearbeiten. 

Die aktuellen Projektschritte sind auf unserem Kandan-Board abgebildet: https://github.com/orgs/it-at-m/projects/36/ 

Weitere Informationen und Kontaktmöglichkeiten: https://enova-editor.oss.muenchen.de/

Installationsanleitung: https://enova-editor.oss.muenchen.de/installation.html

### Kommandozeile

Neben dem Fenster enthält die Auslieferung `eNoVA-editor-cli` (`.cmd` unter Windows, `.sh` unter Linux). Die Kommandozeile verwendet dieselben Konfigurationsdateien und schreibt dieselben Dateinamen neben die Eingabedatei, öffnet aber keinen Browser und fragt nicht nach.

```
eNoVA-editor-cli check  ersuchen.xml [--preview]
eNoVA-editor-cli answer ersuchen.xml --file-number "AZ 1/26" --caseworker "Name" --decision 011=019 [--omit 012] [--no-html]
eNoVA-editor-cli split  ersuchen.xml [--dry-run]
```

`check` zeigt die Ersuchen einer Nachricht mit den jeweils zulässigen Entscheidungen. `answer` braucht je Ersuchen der Nachricht ein `--decision ERSUCHEN=ENTSCHEIDUNG`; ein Ersuchen, das bewusst unbeantwortet bleibt, wird mit `--omit` benannt. Mit `--message-id UUID` und `--created-at 2026-12-06T12:00:00+01:00` ergibt dieselbe Eingabe eine Antwortdatei mit denselben Bytes; der SHA-256 der geschriebenen Datei wird ausgegeben. Enthält eine Nachricht denselben Ersuchen-Code mehrfach, braucht jedes Vorkommen ein `--decision` in der Reihenfolge der Nachricht; eindeutiger ist die Position aus `check`, zum Beispiel `--decision 1:018=001 --decision 2:018=003` (und `--omit 3:011`). Eine Entscheidung kann auch nur für einzelne Grundstücke gelten (Teilentscheidung): `check` nummeriert die Grundstücke, und `--decision 004=005@1 --decision 004=031@2` (mit Position `2:004=005@1`) beantwortet Ersuchen 004 je Grundstück. XJustiz kennt keinen Verweis von einer Sachentscheidung auf ein Grundstück; jede Teilentscheidung steht deshalb als eigene Sachentscheidung in der Antwort, ihr Hinweis nennt die Grundstücke. Zusammen müssen sie jedes Grundstück genau einmal abdecken. Ablehnungen solcher Antworten tragen einen festen Code (`ANSWER_MISSING`, `ANSWER_MISMATCH`, `ANSWER_DUPLICATE`, `REQUEST_INDEX_UNKNOWN`), im JSON als `error.code` mit `error.requestIndex`. `--schema xjustiz_2900_dabag_3_3.xsd` prüft Nachricht und Antwort gegen den XJustiz-Schemasatz (nicht mitgeliefert; eingebundene Dateien werden neben der angegebenen gelesen). `--strict` verlangt `--schema`; eine Antwort wird dann nur gespeichert, wenn die Prüfung ohne Befund durchgelaufen ist. `--profile` prüft zusätzlich Regeln, die das Schema nicht abdeckt (Urkundendaten vorhanden, Rollen- und Beteiligtennummern eindeutig, Verweise auf Rollen gültig); die Befunde tragen einen Code wie `ROLE_NUMBER_DUPLICATE`. `--codelists` prüft jeden Code mit `listVersionID` gegen die Codelisten in `codelists/` (Version eingerichtet, Code enthalten; `CODELIST_VERSION_UNKNOWN`, `CODELIST_CODE_UNKNOWN`); Codes ohne eingerichtete Codeliste werden nicht geprüft. Bei mehreren Prüfungen weist das Ergebnis jede (Schema, Profil, Codelisten) für sich aus, im JSON unter `"checks"`. `--attachment bescheid.pdf [--attachment-sha256 HEX]` nimmt eine Datei als weiteres Dokument in die Antwort auf (sie wird nicht kopiert, sondern gehört unter ihrem Namen zur Antwort). Bei falschem Hash wird nichts gespeichert; da XJustiz kein Feld für einen Hash hat, ist die Dokument-ID aus SHA-256 und Namen der Datei abgeleitet. Ein Name, den die Antwort schon nennt, wird abgelehnt, ebenso immer `xjustiz_nachricht.xml` und `xjustiz_nachricht.xml.pkcs7`. Rückgabewerte: 0 Erfolg, 1 gescheitert (nichts gespeichert), 2 fehlerhafter Aufruf, 3 teilweise gespeichert, 4 unerwarteter Fehler.

Mit `--json` gibt jeder Befehl sein Ergebnis statt als Text als ein JSON-Objekt in einer Zeile auf der Standardausgabe aus, zum Beispiel `{"command":"split","status":"ok","file":"…","dryRun":false,"flurstueckCount":3,"weitereRechteCount":5,"fileCount":4,"files":["…"]}`. Fehler kommen in derselben Form (`"status"` ist `failed`, `partial` oder `unexpected`, dazu `"error":{"message":…,"details":[{"label":…,"value":…}]}`); die Rückgabewerte bleiben wie oben. Zeichen außerhalb von ASCII werden maskiert (`\u00fc`), damit die Ausgabe nicht von der Zeichenkodierung der Konsole abhängt. Nur ein fehlerhafter Aufruf (Rückgabewert 2) wird weiterhin als Text auf der Fehlerausgabe gemeldet.
