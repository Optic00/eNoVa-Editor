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

`check` lists the requests of a message with the decisions each one allows. `answer` needs one `--decision REQUEST=DECISION` per request of the message; a request that is deliberately left unanswered is named with `--omit`. Exit codes: 0 success, 1 failed (nothing saved), 2 wrong usage, 3 partially saved, 4 unexpected error.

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

`check` zeigt die Ersuchen einer Nachricht mit den jeweils zulässigen Entscheidungen. `answer` braucht je Ersuchen der Nachricht ein `--decision ERSUCHEN=ENTSCHEIDUNG`; ein Ersuchen, das bewusst unbeantwortet bleibt, wird mit `--omit` benannt. Rückgabewerte: 0 Erfolg, 1 gescheitert (nichts gespeichert), 2 fehlerhafter Aufruf, 3 teilweise gespeichert, 4 unerwarteter Fehler.
