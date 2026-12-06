"""Vergleich zweier Ergebnisordner (z. B. Portal gegen München) und beider gegen das Soll."""

from __future__ import annotations

import json
from dataclasses import dataclass, field
from pathlib import Path

from .faelle import VERTRAG
from .projektion import INFO, STRENG, projektion, unterschiede, xsd_pruefen

STATUS = ("ACCEPTED", "REJECTED", "ERROR")


class VertragsFehler(ValueError):
    pass


@dataclass
class Seite:
    name: str
    status: str
    befunde: list[str] = field(default_factory=list)
    meldungen: list[str] = field(default_factory=list)
    fach: dict | None = None
    formbefunde: list[dict] = field(default_factory=list)
    schemafehler: list[str] = field(default_factory=list)
    notes: list[str] = field(default_factory=list)
    soll_ok: bool = False
    soll_text: str = ""
    bekannt: str | None = None
    geschlossen: bool = False


def ergebnis_lesen(ordner: Path, fall: str) -> dict | None:
    pfad = ordner / fall / "ergebnis.json"
    if not pfad.exists():
        return None
    daten = json.loads(pfad.read_text(encoding="utf-8"))
    if daten.get("contract") != VERTRAG:
        raise VertragsFehler(f"{pfad}: contract muss {VERTRAG!r} sein, ist {daten.get('contract')!r}")
    if daten.get("case") != fall:
        raise VertragsFehler(f"{pfad}: case muss {fall!r} sein, ist {daten.get('case')!r}")
    if daten.get("status") not in STATUS:
        raise VertragsFehler(f"{pfad}: status muss einer von {STATUS} sein, ist {daten.get('status')!r}")
    if daten["status"] == "ACCEPTED" and not daten.get("answerFile"):
        raise VertragsFehler(f"{pfad}: bei ACCEPTED ist answerFile Pflicht")
    return daten


def _ersuchen_id(fall_ordner: Path) -> str | None:
    import xml.etree.ElementTree as ET

    root = ET.parse(fall_ordner / "ersuchen.xml").getroot()
    el = root.find(".//{http://www.xjustiz.de}absender/{http://www.xjustiz.de}eigeneNachrichtenID")
    return None if el is None else (el.text or "").strip()


def seite_bewerten(name: str, ordner: Path, fall_ordner: Path, soll: dict, xsd: Path | None,
                   bekannte: dict) -> Seite:
    fall = fall_ordner.name
    daten = ergebnis_lesen(ordner, fall)
    if daten is None:
        seite = Seite(name, "FEHLT")
        seite.soll_text = "kein Ergebnis geliefert"
        return seite

    seite = Seite(
        name, daten["status"],
        befunde=[b.get("code", "OTHER") for b in daten.get("findings") or []],
        meldungen=[b.get("message", "") for b in daten.get("findings") or []],
        notes=list(daten.get("notes") or []),
    )

    if seite.status == "ACCEPTED":
        antwort = ordner / fall / daten["answerFile"]
        p = projektion(antwort, _ersuchen_id(fall_ordner))
        seite.fach = p["fach"]
        seite.formbefunde = p["befunde"]
        if xsd is not None:
            seite.schemafehler = xsd_pruefen(antwort, xsd)

    # Soll-Abgleich
    if soll["status"] == "ACCEPTED":
        probleme = []
        if seite.status != "ACCEPTED":
            probleme.append(f"{seite.status} statt ACCEPTED ({', '.join(seite.befunde) or 'ohne Befund'})")
        else:
            auswahl = json.loads((fall_ordner / "auswahl.json").read_text(encoding="utf-8"))["decisions"]
            erwartet = [e["decisionCode"] for e in auswahl]
            ist = [e["code"] for e in seite.fach["entscheidungen"]]
            if ist != erwartet:
                probleme.append(f"Entscheidungen {ist} statt {erwartet}")
            else:
                # Teilentscheidungen: Die Grundstücke im Hinweis müssen denen der Auswahl entsprechen.
                erwartet_g = [sorted(e.get("parcels") or []) for e in auswahl]
                ist_g = [e.get("grundstuecke", []) for e in seite.fach["entscheidungen"]]
                if ist_g != erwartet_g:
                    probleme.append(f"Grundstücke je Entscheidung {ist_g} statt {erwartet_g}")
            if seite.formbefunde:
                probleme.append("Formbefunde: " + ", ".join(b["code"] for b in seite.formbefunde))
            if seite.schemafehler:
                probleme.append(f"{len(seite.schemafehler)} Schemafehler")
        seite.soll_ok = not probleme
        seite.soll_text = "; ".join(probleme) or "wie Soll"
    else:
        erwartete = set(soll["findings"])
        if seite.status == "REJECTED":
            seite.soll_ok = bool(erwartete & set(seite.befunde)) or not erwartete
            seite.soll_text = ("wie Soll" if seite.soll_ok else
                               f"abgelehnt, aber mit {', '.join(seite.befunde) or 'ohne Code'} "
                               f"statt {', '.join(sorted(erwartete))}")
        elif seite.status == "ACCEPTED":
            hinweise = sorted({b["code"] for b in seite.formbefunde} & erwartete)
            seite.soll_text = "angenommen statt abgelehnt" + (
                f" (Antwort zeigt selbst {', '.join(hinweise)})" if hinweise else "")
        else:
            seite.soll_text = f"{seite.status} statt REJECTED"

    luecke = bekannte.get((fall, name))
    if not seite.soll_ok:
        # Eine bekannte Lücke deckt nur genau das beschriebene Verhalten, nie einen technischen Fehler.
        if luecke and seite.status == luecke["status"]:
            seite.bekannt = luecke["reason"]
    elif luecke:
        seite.notes.append("Als bekannte Lücke geführt, verhält sich aber wie Soll: Eintrag in "
                           "der Lückendatei (--bekannt) prüfen und entfernen.")
        seite.geschlossen = True
    return seite


@dataclass
class FallErgebnis:
    fall: str
    titel: str
    soll: dict
    a: Seite
    b: Seite | None
    streng: list[dict] = field(default_factory=list)
    info: list[dict] = field(default_factory=list)
    urteil: str = ""
    bewertung: str = ""  # OK, BEKANNT, ABWEICHUNG

    def als_json(self) -> dict:
        def seite(s: Seite | None):
            if s is None:
                return None
            return {"name": s.name, "status": s.status, "findings": s.befunde, "messages": s.meldungen,
                    "matchesExpected": s.soll_ok, "expectedText": s.soll_text, "knownGap": s.bekannt,
                    "formFindings": s.formbefunde, "schemaErrors": s.schemafehler, "notes": s.notes}
        return {"case": self.fall, "title": self.titel, "expected": self.soll, "a": seite(self.a),
                "b": seite(self.b), "strictDifferences": self.streng, "infoDifferences": self.info,
                "verdict": self.urteil, "rating": self.bewertung}


def bekannte_lesen(pfad: Path | None) -> dict:
    if pfad is None or not pfad.is_file() or pfad.stat().st_size == 0:
        return {}
    daten = json.loads(pfad.read_text(encoding="utf-8"))
    luecken = {}
    for e in daten.get("knownGaps", []):
        if e.get("status") not in ("ACCEPTED", "REJECTED"):
            raise VertragsFehler(f"{pfad}: knownGaps[{e.get('case')}] braucht status ACCEPTED oder REJECTED")
        luecken[(e["case"], e["side"])] = {"status": e["status"], "reason": e["reason"]}
    return luecken


def vergleichen(faelle: Path, a: tuple[str, Path], b: tuple[str, Path] | None,
                xsd: Path | None = None, bekannt: Path | None = None) -> list[FallErgebnis]:
    bekannte = bekannte_lesen(bekannt)
    ergebnisse = []
    for fall_ordner in sorted(p for p in faelle.iterdir() if (p / "soll.json").exists()):
        soll = json.loads((fall_ordner / "soll.json").read_text(encoding="utf-8"))
        sa = seite_bewerten(a[0], a[1], fall_ordner, soll, xsd, bekannte)
        sb = seite_bewerten(b[0], b[1], fall_ordner, soll, xsd, bekannte) if b else None
        fe = FallErgebnis(fall_ordner.name, soll.get("title", ""), soll, sa, sb)

        if sb is not None:
            if sa.status == sb.status == "ACCEPTED":
                fe.streng = unterschiede(sa.fach, sb.fach, STRENG)
                fe.info = unterschiede(sa.fach, sb.fach, INFO)
                fe.urteil = "gleiche Fachdaten" if not fe.streng else f"{len(fe.streng)} Fachunterschiede"
            elif sa.status == sb.status == "REJECTED":
                gleich = set(sa.befunde) == set(sb.befunde)
                fe.urteil = "beide abgelehnt" + ("" if gleich else " (verschiedene Befundcodes)")
            else:
                fe.urteil = f"Urteil verschieden: {sa.status} / {sb.status}"

        seiten = [s for s in (sa, sb) if s is not None]
        abweichend = [s for s in seiten if not s.soll_ok]
        if fe.streng:
            # Fachunterschied bei beiderseitiger Annahme ist nie "bekannt": genau dafür gibt es den Test.
            fe.bewertung = "ABWEICHUNG"
        elif not abweichend:
            fe.bewertung = "OK"
        elif all(s.bekannt for s in abweichend):
            fe.bewertung = "BEKANNT"
        else:
            fe.bewertung = "ABWEICHUNG"
        ergebnisse.append(fe)
    return ergebnisse


def bericht_markdown(ergebnisse: list[FallErgebnis], a: str, b: str | None) -> str:
    zeilen = [f"# Differenztest {a}" + (f" gegen {b}" if b else " gegen Soll"), ""]
    zaehler = {k: sum(1 for e in ergebnisse if e.bewertung == k) for k in ("OK", "BEKANNT", "ABWEICHUNG")}
    zeilen.append(f"{len(ergebnisse)} Fälle: {zaehler['OK']} OK, {zaehler['BEKANNT']} bekannte Lücke, "
                  f"{zaehler['ABWEICHUNG']} neue Abweichung.")
    zeilen.append("")
    kopf = ["Fall", "Soll", a]
    if b:
        kopf += [b, f"{a} / {b}"]
    kopf.append("Bewertung")
    zeilen.append("| " + " | ".join(kopf) + " |")
    zeilen.append("|" + "---|" * len(kopf))

    def zelle(s: Seite) -> str:
        text = s.status + (f" {','.join(s.befunde)}" if s.befunde else "")
        return text if s.soll_ok else f"{text} ⚠ {s.soll_text}"

    for e in ergebnisse:
        soll = e.soll["status"] + (f" {','.join(e.soll['findings'])}" if e.soll["findings"] else "")
        reihe = [e.fall, soll, zelle(e.a)]
        if b:
            reihe += [zelle(e.b), e.urteil]
        reihe.append(e.bewertung)
        zeilen.append("| " + " | ".join(x.replace("|", "/") for x in reihe) + " |")

    details = [e for e in ergebnisse
               if e.bewertung != "OK" or e.info or any(s and s.geschlossen for s in (e.a, e.b))]
    if details:
        zeilen += ["", "## Einzelheiten", ""]
    for e in details:
        zeilen.append(f"### {e.fall}: {e.titel}")
        for s in [x for x in (e.a, e.b) if x is not None]:
            if s.soll_ok and not s.geschlossen:
                continue
            if s.geschlossen:
                zeilen.append(f"- {s.name}: bekannte Lücke ist geschlossen, Eintrag entfernen")
                continue
            zeilen.append(f"- {s.name}: {s.soll_text}" + (f" (bekannte Lücke: {s.bekannt})" if s.bekannt else ""))
            for m in s.meldungen:
                zeilen.append(f"  - Meldung {s.name}: {m}")
            for n in s.notes:
                zeilen.append(f"  - Hinweis {s.name}: {n}")
            for f in s.schemafehler[:5]:
                zeilen.append(f"  - Schema {s.name}: {f}")
        for d in e.streng:
            zeilen.append(f"- Fachunterschied `{d['field']}`: {json.dumps(d['a'], ensure_ascii=False)} / "
                          f"{json.dumps(d['b'], ensure_ascii=False)}")
        for d in e.info:
            zeilen.append(f"- Info `{d['field']}`: {json.dumps(d['a'], ensure_ascii=False)} / "
                          f"{json.dumps(d['b'], ensure_ascii=False)}")
        zeilen.append("")
    return "\n".join(zeilen).rstrip() + "\n"
