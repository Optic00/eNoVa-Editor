"""Synthetische Fälle für den Differenztest (Nachricht 2900003, XJustiz 3.6.2).

Grundlage ist das öffentliche Demo-Ersuchen des Repositorys
(``demo-output/xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml``).
Jeder Fall wandelt es gezielt ab. Alle Personen, Nummern und Aktenzeichen sind
synthetisch oder stammen aus dem öffentlichen Demo.

Die Fälle werden deterministisch erzeugt: gleicher Stand ergibt gleiche Bytes.
"""

from __future__ import annotations

import json
import re
import uuid
from dataclasses import dataclass
from pathlib import Path

VERTRAG = "enova-difftest/1"

DEMO_ERSUCHEN = Path("demo-output/xjustiz_nachricht_beispiel_ersuchenSachentscheidung_mehrfach.xml")

# Feste Namensraum-UUID, damit Nachrichten-IDs reproduzierbar sind.
_UUID_NS = uuid.UUID("6f1f4f4e-2c1a-4e8e-9a51-000000002903")


@dataclass(frozen=True)
class Entscheidung:
    """Antwort auf eine Frage, angesprochen über ihre Position im Ersuchen (ab 1)."""

    request_index: int
    request_code: str
    decision_code: str
    # Rollennummern der Adressaten. None = Regel der Gegenseite (München: alle 057, 072, 088, 168).
    addressees: tuple[int, ...] | None = None
    # Teilentscheidung: Nummern der Grundstücke (beschreibungDesBetroffenenRechts in Reihenfolge, ab 1).
    # None = die Entscheidung gilt für alle Grundstücke.
    parcels: tuple[int, ...] | None = None

    def als_json(self) -> dict:
        eintrag = {
            "requestIndex": self.request_index,
            "requestCode": self.request_code,
            "decisionCode": self.decision_code,
        }
        if self.addressees is not None:
            eintrag["addressees"] = list(self.addressees)
        if self.parcels is not None:
            eintrag["parcels"] = list(self.parcels)
        return eintrag


@dataclass(frozen=True)
class Fall:
    id: str
    titel: str
    # Fragecodes in Reihenfolge des Ersuchens, optional mit Hinweistext je Frage.
    fragen: tuple[str, ...]
    entscheidungen: tuple[Entscheidung, ...]
    # Soll: "ACCEPTED" oder "REJECTED"; bei Ablehnung die erwarteten Befundcodes.
    soll_status: str
    soll_befunde: tuple[str, ...] = ()
    hinweise: tuple[str, ...] | None = None
    ohne_urkunde: bool = False
    rollennummer_doppelt: bool = False
    weitere_adressaten: bool = False
    # Ersetzt alle Namen, Anschriften und Grundbuchangaben des Demo-Ersuchens durch fiktive
    # (Musterstraße 1, 00000 Teststadt). Für neue Fälle; die alten bleiben bytegleich.
    fiktiv: bool = False
    notiz: str = ""

    @property
    def message_id(self) -> str:
        return str(uuid.uuid5(_UUID_NS, "ersuchen/" + self.id))

    @property
    def answer_message_id(self) -> str:
        return str(uuid.uuid5(_UUID_NS, "antwort/" + self.id))


def E(index: int, frage: str, entscheidung: str, adressaten: tuple[int, ...] | None = None,
      grundstuecke: tuple[int, ...] | None = None) -> Entscheidung:
    return Entscheidung(index, frage, entscheidung, adressaten, grundstuecke)


FAELLE: tuple[Fall, ...] = (
    Fall("T1_018_001", "018 mit Entscheidung 001",
         ("018",), (E(1, "018", "001"),), "ACCEPTED"),
    Fall("T2_018_003", "018 mit Entscheidung 003",
         ("018",), (E(1, "018", "003"),), "ACCEPTED"),
    Fall("T3_mehrfrage", "Mischersuchen 001, 004, 018 in Ersuchen-Reihenfolge",
         ("001", "004", "018"), (E(1, "001", "003"), E(2, "004", "005"), E(3, "018", "001")), "ACCEPTED"),
    Fall("T4_018_doppelt", "zweimal 018 für verschiedene Flurstücke, Antworten 001 und 003",
         ("018", "018"), (E(1, "018", "001"), E(2, "018", "003")), "ACCEPTED",
         hinweise=("Flurstueck 12/1", "Flurstueck 12/2"),
         notiz="Zuordnung je Frage statt je Fragecode."),
    Fall("T5_mehrere_adressaten", "018 mit zwei Erwerbern, Veräußerer und sonstigem Vertreter",
         ("018",), (E(1, "018", "001"),), "ACCEPTED", weitere_adressaten=True),
    Fall("F1_ohne_urkunde", "Ersuchen ohne datenDerUrkunde",
         ("018",), (E(1, "018", "001"),), "REJECTED", ("DOCUMENT_MISSING",), ohne_urkunde=True),
    Fall("F2_teilantwort_fehlt", "Mischersuchen, Antwort auf Frage 2 (004) fehlt",
         ("001", "004", "018"), (E(1, "001", "003"), E(3, "018", "001")), "REJECTED", ("ANSWER_MISSING",)),
    Fall("F3_teilantwort_falsch_zugeordnet", "Mischersuchen, Antwort an Position 3 nennt Fragecode 004 statt 018",
         ("001", "004", "018"), (E(1, "001", "003"), E(2, "004", "005"), E(3, "004", "006")),
         "REJECTED", ("ANSWER_MISMATCH",)),
    Fall("F4_entscheidung_unzulaessig", "018 mit Entscheidung 005 (für 018 nicht zulässig)",
         ("018",), (E(1, "018", "005"),), "REJECTED", ("DECISION_NOT_ALLOWED",)),
    Fall("F5_keine_antwort", "Ersuchen ohne jede Entscheidung",
         ("018",), (), "REJECTED", ("ANSWER_MISSING",)),
    Fall("F6_rollennummer_doppelt", "Erwerber und Veräußerer tragen dieselbe Rollennummer",
         ("018",), (E(1, "018", "001"),), "REJECTED", ("ADDRESSEE_AMBIGUOUS",), rollennummer_doppelt=True),
    Fall("F7_adressat_unbekannt", "Adressatenreferenz auf nicht vorhandene Rollennummer 9",
         ("018",), (E(1, "018", "001", (3, 9)),), "REJECTED", ("ADDRESSEE_UNKNOWN",)),
    Fall("T6_teilentscheidung", "004 je Grundstück verschieden (Grundstück 1: 005, Grundstück 2: 031), dazu 018",
         ("004", "018"),
         (E(1, "004", "005", grundstuecke=(1,)), E(1, "004", "031", grundstuecke=(2,)), E(2, "018", "001")),
         "ACCEPTED", fiktiv=True,
         notiz="Teilentscheidung: je Grundstück eine eigene Sachentscheidung, das Grundstück steht im Hinweis "
               "(XJustiz 3.6.2 hat keinen Verweis von der Sachentscheidung auf ein Grundstück)."),
    Fall("F8_teilentscheidung_unvollstaendig", "004 nur für Grundstück 1 entschieden, Grundstück 2 offen",
         ("004",), (E(1, "004", "005", grundstuecke=(1,)),), "REJECTED", ("PARCEL_SCOPE_INVALID",), fiktiv=True),
)

BEFUNDCODES = {
    "DOCUMENT_MISSING": "Im Ersuchen fehlen die Urkundendaten (datenDerUrkunde).",
    "ANSWER_MISSING": "Mindestens eine Frage des Ersuchens hat keine Entscheidung.",
    "ANSWER_MISMATCH": "Eine Entscheidung nennt einen anderen Fragecode als die Frage an dieser Position.",
    "ANSWER_DUPLICATE": "Dieselbe Frage ist mehrfach beantwortet.",
    "REQUEST_INDEX_UNKNOWN": "Eine Entscheidung nennt eine Position, die es im Ersuchen nicht gibt.",
    "DECISION_NOT_ALLOWED": "Die Entscheidung ist für den Fragecode nicht zulässig.",
    "ADDRESSEE_AMBIGUOUS": "Eine Rollennummer ist im Ersuchen mehrfach vergeben.",
    "ADDRESSEE_UNKNOWN": "Eine Adressatenreferenz zeigt auf keine vorhandene Rolle.",
    "SCHEMA_INVALID": "Die Antwort verletzt das XJustiz-Schema.",
    "REQUEST_REPEATED": "Nur München: Fragecode mehrfach, eine Zuordnung je Frage ist nicht möglich.",
    "VERSION_UNSUPPORTED": "Nur München: Die XJustiz-Version wird nicht unterstützt.",
    "PARCEL_SCOPE_INVALID": "Die Teilentscheidungen zu einer Frage decken die Grundstücke nicht genau einmal ab "
                            "(fehlendes, doppeltes oder unbekanntes Grundstück).",
    "REQUEST_UNSUPPORTED": "Das System kennt die Ersuchensart nicht (keine Entscheidungen hinterlegt).",
    "OTHER": "Ablehnung ohne passenden Befundcode.",
}


def _gegenstand(fall: Fall) -> str:
    teile = []
    for i, code in enumerate(fall.fragen):
        hinweis = ""
        if fall.hinweise:
            hinweis = f"<tns:hinweise_sonstige>{fall.hinweise[i]}</tns:hinweise_sonstige>"
        teile.append(
            "<tns:ersuchenSachentscheidung>"
            f'<tns:ersuchenSachentscheidung listVersionID="1.1"><code>{code}</code></tns:ersuchenSachentscheidung>'
            f"{hinweis}</tns:ersuchenSachentscheidung>"
        )
    return "<tns:auswahl_GegenstandDerNachricht>" + "".join(teile) + "</tns:auswahl_GegenstandDerNachricht>"


def _weitere_beteiligungen() -> str:
    # Zweiter Erwerber (072) und sonstiger Vertreter (152), synthetische Namen.
    teile = []
    for rollennummer, code, beteiligtennummer, name in ((5, "072", 4, "PersonE"), (6, "152", 5, "PersonF")):
        teile.append(
            "<tns:beteiligung><tns:rolle>"
            f"<tns:rollennummer>{rollennummer}</tns:rollennummer>"
            f'<tns:rollenbezeichnung listVersionID="3.5"><code>{code}</code></tns:rollenbezeichnung>'
            "</tns:rolle><tns:beteiligter>"
            f"<tns:beteiligtennummer>{beteiligtennummer}</tns:beteiligtennummer>"
            "<tns:auswahl_beteiligter><tns:natuerlichePerson><tns:vollerName>"
            f"<tns:vorname>Syn</tns:vorname><tns:nachname>{name}</tns:nachname>"
            "</tns:vollerName></tns:natuerlichePerson></tns:auswahl_beteiligter>"
            "</tns:beteiligter></tns:beteiligung>"
        )
    return "".join(teile)


def ersuchen_xml(demo: str, fall: Fall) -> str:
    """Erzeugt das Ersuchen eines Falls aus dem Demo-Text (rein textuelle, gezielte Abwandlung)."""

    s, n = re.subn(
        r"<tns:auswahl_GegenstandDerNachricht>.*?</tns:auswahl_GegenstandDerNachricht>",
        lambda _m: _gegenstand(fall), demo, count=1, flags=re.S,
    )
    _pruefe(n, "auswahl_GegenstandDerNachricht")

    s, n = re.subn(r"(<tns:eigeneNachrichtenID>)[^<]*(</tns:eigeneNachrichtenID>)",
                   lambda m: m.group(1) + fall.message_id + m.group(2), s, count=1)
    _pruefe(n, "eigeneNachrichtenID")

    if fall.ohne_urkunde:
        s, n = re.subn(r"\s*<tns:datenDerUrkunde>.*?</tns:datenDerUrkunde>", "", s, count=1, flags=re.S)
        _pruefe(n, "datenDerUrkunde")

    if fall.rollennummer_doppelt:
        # Erwerber (Rolle 4, Code 072) bekommt die Rollennummer des Veräußerers (3, Code 168).
        s, n = re.subn(r"<tns:rollennummer>4</tns:rollennummer>", "<tns:rollennummer>3</tns:rollennummer>", s)
        _pruefe(n, "rollennummer 4")

    if fall.weitere_adressaten:
        ende = s.rfind("</tns:beteiligung>")
        _pruefe(1 if ende >= 0 else 0, "beteiligung")
        ende += len("</tns:beteiligung>")
        s = s[:ende] + _weitere_beteiligungen() + s[ende:]

    if fall.fiktiv:
        s = _fiktiv(s)

    return s


def _fiktiv(s: str) -> str:
    """Ersetzt Namen, Anschriften und Grundbuchangaben durch fiktive Werte.

    Im Fachteil (betroffene Grundstücke) zählen die Hausnummern ab 1, damit Grundstück 1
    „Musterstraße 1, 00000 Teststadt“ heißt; in den Grunddaten ab 11.
    """

    # Kommentare des Demos nennen reale Stellen und Personen; sie tragen keine Fachdaten.
    s = re.sub(r"<!--.*?-->", "", s, flags=re.S)
    s = re.sub(r"(<tns:sonstige>)Notar[^<]*(</tns:sonstige>)", r"\1Notariat Teststadt\2", s)
    s = re.sub(r"(<tns:sonstige>)LH [^<]*(</tns:sonstige>)", r"\1Stadt Teststadt\2", s)

    grenze = s.index("<tns:fachdaten")
    kopf, fach = s[:grenze], s[grenze:]

    def ersetzen(text: str, erste_hausnummer: int) -> str:
        nummer = iter(range(erste_hausnummer, erste_hausnummer + 100))
        text = re.sub(r"(<tns:strasse>)[^<]*(</tns:strasse>)", r"\1Musterstraße\2", text)
        text = re.sub(r"(<tns:hausnummer>)[^<]*(</tns:hausnummer>)",
                      lambda m: f"{m.group(1)}{next(nummer)}{m.group(2)}", text)
        text = re.sub(r"(<tns:postleitzahl>)[^<]*(</tns:postleitzahl>)", r"\g<1>00000\2", text)
        for element, wert in (("ort", "Teststadt"), ("amtsgericht", "Teststadt"), ("grundbuchbezirk", "Testbezirk")):
            text = re.sub(rf"(<tns:{element}>)[^<]*(</tns:{element}>)", rf"\g<1>{wert}\2", text)
        buchstabe = iter("ABCDEFGHIJ")
        text = re.sub(r"(<tns:vorname>)[^<]*(</tns:vorname>)", r"\1Testvorname\2", text)
        text = re.sub(r"(<tns:nachname>)[^<]*(</tns:nachname>)",
                      lambda m: f"{m.group(1)}Person{next(buchstabe)}{m.group(2)}", text)
        return text

    return ersetzen(kopf, 11) + ersetzen(fach, 1)


def _pruefe(anzahl: int, was: str) -> None:
    if anzahl == 0:
        raise ValueError(f"Demo-Ersuchen hat nicht die erwartete Form: {was} nicht gefunden.")


def auswahl_json(fall: Fall) -> dict:
    """Eingabe für beide Seiten: welche Frage wie beantwortet wird."""

    return {
        "contract": VERTRAG,
        "case": fall.id,
        "fileNumber": "AZ-SYN-" + fall.id.split("_")[0],
        "caseworker": "Bürgermeister",
        "messageId": fall.answer_message_id,
        "createdAt": "2026-12-06T12:00:00+01:00",
        "decisions": [e.als_json() for e in fall.entscheidungen],
    }


def soll_json(fall: Fall) -> dict:
    return {
        "contract": VERTRAG,
        "case": fall.id,
        "title": fall.titel,
        "status": fall.soll_status,
        "findings": list(fall.soll_befunde),
        "note": fall.notiz or None,
    }


def erzeugen(repo: Path, ziel: Path) -> list[Path]:
    """Schreibt je Fall ersuchen.xml, auswahl.json und soll.json nach ziel/<Fall-ID>/."""

    demo = (repo / DEMO_ERSUCHEN).read_text(encoding="utf-8")
    geschrieben = []
    katalog = []

    for fall in FAELLE:
        ordner = ziel / fall.id
        ordner.mkdir(parents=True, exist_ok=True)
        _schreibe(ordner / "ersuchen.xml", ersuchen_xml(demo, fall))
        _schreibe(ordner / "auswahl.json", _json(auswahl_json(fall)))
        _schreibe(ordner / "soll.json", _json(soll_json(fall)))
        geschrieben.append(ordner)
        katalog.append({"case": fall.id, "title": fall.titel, "status": fall.soll_status,
                        "findings": list(fall.soll_befunde)})

    _schreibe(ziel / "faelle.json", _json({"contract": VERTRAG, "cases": katalog,
                                          "findingCodes": BEFUNDCODES}))
    return geschrieben


def _json(daten: dict) -> str:
    return json.dumps(daten, ensure_ascii=False, indent=2) + "\n"


def _schreibe(pfad: Path, text: str) -> None:
    pfad.write_bytes(text.encode("utf-8"))
