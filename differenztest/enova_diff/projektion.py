"""Fachprojektion einer Antwort 2900003.

Zwei Antworten auf dasselbe Ersuchen sind nie bytegleich: Nachrichten-ID,
Erstellungszeitpunkt, Herstellerangaben, Absenderdaten und Kommentare hängen
vom erzeugenden System ab. Verglichen wird deshalb nur, was fachlich gleich
sein muss. Alles andere wird geprüft (Form), aber nicht verglichen.

Nur Standardbibliothek, damit der Baustein ohne Abhängigkeiten läuft.
"""

from __future__ import annotations

import re
import xml.etree.ElementTree as ET
from pathlib import Path

NS = {"t": "http://www.xjustiz.de"}
T = "{http://www.xjustiz.de}"

# Felder, die zwischen zwei Systemen übereinstimmen müssen.
STRENG = ("nachrichtentyp", "xjustizVersion", "bezug", "verfahrensnummer", "urkunde",
          "entscheidungen", "betroffeneRechte")
# Felder, die nur berichtet werden.
INFO = ("beteiligte", "hinweise", "aktenzeichen")

# XJustiz 3.6.2 verweist von einer Sachentscheidung nicht auf ein Grundstück. Eine Teilentscheidung
# nennt ihre Grundstücke deshalb im Hinweis, etwa "…; gilt für Grundstück 1: Musterstraße 1, …" oder
# "Gilt für: Grundstück 2: …". Gelesen werden nur die Nummern hinter "gilt für".
_GILT_FUER = re.compile(r"gilt für:?(.*)", re.I | re.S)
_GRUNDSTUECK = re.compile(r"Grundstück (\d+):")


def grundstuecke(hinweis: str | None) -> list[int]:
    """Nummern der Grundstücke, für die eine Teilentscheidung laut Hinweis gilt; leer: für alle."""

    treffer = _GILT_FUER.search(hinweis or "")
    if not treffer:
        return []
    return sorted({int(n) for n in _GRUNDSTUECK.findall(treffer.group(1))})


_UUID = re.compile(r"^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
_ZEITPUNKT = re.compile(r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?(Z|[+-]\d{2}:\d{2})$")


def _text(element: ET.Element | None, pfad: str) -> str | None:
    if element is None:
        return None
    gefunden = element.find(pfad, NS)
    if gefunden is None or gefunden.text is None:
        return None
    return " ".join(gefunden.text.split())


def _code(element: ET.Element | None) -> str | None:
    if element is None:
        return None
    code = element.find("code")
    return None if code is None or code.text is None else code.text.strip()


def _name(beteiligter: ET.Element | None) -> str | None:
    if beteiligter is None:
        return None
    person = beteiligter.find(".//t:natuerlichePerson/t:vollerName", NS)
    if person is not None:
        teile = [_text(person, "t:vorname"), _text(person, "t:nachname")]
        return " ".join(t for t in teile if t)
    org = beteiligter.find(".//t:organisation", NS)
    if org is not None:
        return _text(org, ".//t:bezeichnung.aktuell") or _text(org, ".//t:bezeichnung")
    return _text(beteiligter, ".//t:sonstige")


def rollen(root: ET.Element) -> dict[str, list[dict]]:
    """Rollennummer -> alle Rollen mit dieser Nummer (Rollencode, Name des Beteiligten)."""

    ergebnis: dict[str, list[dict]] = {}
    for beteiligung in root.iterfind(".//t:grunddaten/t:verfahrensdaten/t:beteiligung", NS):
        name = _name(beteiligung.find("t:beteiligter", NS))
        for rolle in beteiligung.iterfind("t:rolle", NS):
            nummer = _text(rolle, "t:rollennummer")
            code = _code(rolle.find("t:rollenbezeichnung", NS))
            ergebnis.setdefault(nummer or "?", []).append({"rolle": code, "name": name})
    return ergebnis


def projektion(pfad: Path, ersuchen_id: str | None = None) -> dict:
    """Liest eine Antwort und gibt ihre Fachprojektion samt Formbefunden zurück."""

    root = ET.parse(pfad).getroot()
    befunde: list[dict] = []
    kopf = root.find("t:nachrichtenkopf", NS)
    rollentabelle = rollen(root)

    def befund(code: str, text: str) -> None:
        befunde.append({"code": code, "message": text})

    eigene_id = _text(kopf, "t:absender/t:eigeneNachrichtenID")
    if not eigene_id or not _UUID.match(eigene_id):
        befund("FORM_MESSAGE_ID", f"eigeneNachrichtenID fehlt oder ist keine UUID: {eigene_id!r}")
    zeitpunkt = _text(kopf, "t:erstellungszeitpunkt")
    if not zeitpunkt or not _ZEITPUNKT.match(zeitpunkt):
        befund("FORM_TIMESTAMP", f"erstellungszeitpunkt fehlt oder ist kein ISO-Zeitpunkt: {zeitpunkt!r}")

    bezug = _text(kopf, "t:empfaenger/t:fremdeNachrichtenID")
    if ersuchen_id is not None and bezug != ersuchen_id:
        befund("FORM_REFERENCE", f"fremdeNachrichtenID {bezug!r} passt nicht zum Ersuchen {ersuchen_id!r}")

    for nummer, eintraege in sorted(rollentabelle.items()):
        if len(eintraege) > 1:
            befund("ADDRESSEE_AMBIGUOUS", f"Rollennummer {nummer} ist {len(eintraege)}-mal vergeben")

    entscheidungen = []
    hinweise = []
    for se in root.iterfind(".//t:fachdaten/t:auswahl_GegenstandDerNachricht/t:sachentscheidung", NS):
        code_el = se.find("t:sachentscheidung", NS)
        adressaten = []
        for ref in se.iterfind("t:adressatDerSachentscheidung/t:ref.rollennummer", NS):
            nummer = (ref.text or "").strip()
            treffer = rollentabelle.get(nummer, [])
            if not treffer:
                befund("ADDRESSEE_UNKNOWN", f"Adressat verweist auf nicht vorhandene Rollennummer {nummer}")
                adressaten.append({"rolle": None, "name": None, "ref": nummer})
            else:
                adressaten.extend(treffer)
        if not adressaten:
            befund("FORM_NO_ADDRESSEE", f"Sachentscheidung {_code(code_el)} hat keinen Adressaten")
        hinweis = _text(se, "t:hinweise_sonstige")
        entscheidungen.append({
            "code": _code(code_el),
            "listVersionID": None if code_el is None else code_el.get("listVersionID"),
            "adressaten": sorted(adressaten, key=lambda a: (a.get("rolle") or "", a.get("name") or "")),
            "grundstuecke": grundstuecke(hinweis),
        })
        hinweise.append(hinweis)

    urkunde_el = root.find(".//t:fachdaten/t:datenDerUrkunde", NS)
    urkunde = None
    if urkunde_el is not None:
        urkunde = {"urNr": _text(urkunde_el, "t:urNr"), "urkundsdatum": _text(urkunde_el, "t:urkundsdatum")}

    rechte = []
    for fl in root.iterfind(".//t:fachdaten/t:beschreibungDesBetroffenenRechts//t:identifikationFlurstueck", NS):
        nenner = _text(fl, "t:flurstuecksnummer/t:nenner")
        rechte.append(f"{_text(fl, 't:gemarkungsschluessel')}-{_text(fl, 't:flurstuecksnummer/t:zaehler')}"
                      + (f"/{nenner}" if nenner else ""))

    beteiligte = sorted(
        {(e["rolle"] or "", e["name"] or "") for eintraege in rollentabelle.values() for e in eintraege}
    )

    return {
        "fach": {
            "nachrichtentyp": root.tag.replace(T, ""),
            "xjustizVersion": None if kopf is None else kopf.get("xjustizVersion"),
            "bezug": {
                "fremdeNachrichtenID": bezug,
                "empfaengerAktenzeichen": _text(kopf, "t:empfaenger/t:auswahl_aktenzeichen/t:aktenzeichen.freitext"),
            },
            "verfahrensnummer": _text(root, "t:grunddaten/t:verfahrensdaten/t:verfahrensnummer"),
            "urkunde": urkunde,
            "entscheidungen": entscheidungen,
            "betroffeneRechte": sorted(rechte),
            "beteiligte": [{"rolle": r, "name": n} for r, n in beteiligte],
            "hinweise": hinweise,
            "aktenzeichen": _text(kopf, "t:absender/t:aktenzeichen"),
        },
        "befunde": befunde,
    }


def unterschiede(a: dict, b: dict, felder: tuple[str, ...]) -> list[dict]:
    """Feldweise Unterschiede zweier Fachprojektionen (nur die genannten Felder)."""

    ergebnis = []
    for feld in felder:
        _diff(feld, a.get(feld), b.get(feld), ergebnis)
    return ergebnis


def _diff(pfad: str, a, b, ergebnis: list[dict]) -> None:
    if isinstance(a, dict) and isinstance(b, dict):
        for key in sorted(set(a) | set(b)):
            _diff(f"{pfad}.{key}", a.get(key), b.get(key), ergebnis)
    elif isinstance(a, list) and isinstance(b, list) and len(a) == len(b):
        for i, (x, y) in enumerate(zip(a, b)):
            _diff(f"{pfad}[{i + 1}]", x, y, ergebnis)
    elif a != b:
        ergebnis.append({"field": pfad, "a": a, "b": b})


def xsd_pruefen(pfad: Path, xsd: Path) -> list[str]:
    """Optionale Schemaprüfung mit lxml. Ohne lxml wird die Prüfung abgelehnt, nicht übersprungen."""

    try:
        from lxml import etree  # type: ignore
    except ImportError as fehler:  # pragma: no cover - abhängig von der Umgebung
        raise RuntimeError("Für --xsd wird das Paket lxml benötigt (pip install lxml).") from fehler

    schema = _schemas.get(xsd)
    if schema is None:
        schema = _schemas[xsd] = etree.XMLSchema(etree.parse(str(xsd)))
    dokument = etree.parse(str(pfad))
    if schema.validate(dokument):
        return []
    return [f"Zeile {e.line}: {e.message}" for e in schema.error_log]


_schemas: dict = {}
