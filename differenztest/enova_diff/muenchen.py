"""Adapter: lässt die Münchner CLI jeden Fall beantworten und schreibt das Ergebnis im Vertragsformat.

Zwei Modi, passend zum Stand der CLI:

- ``basis`` (refactor/javafx-free-core): Zuordnung über den Fragecode, keine
  übergebbare Nachrichten-ID, keine Prüfung. Fehler werden über die deutschen
  Meldungstexte auf Befundcodes abgebildet.
- ``erweitert`` (feature/portal-gaps): Zuordnung je Position (``--decision 2:018=003``),
  ``--message-id``/``--created-at``, blockierende Schema- und Profilprüfung
  (``--strict --schema --profile``) und feste Fehlercodes der CLI.

Adressaten kann keine der beiden Varianten übernehmen. Der Adapter vermerkt jede
solche Lücke unter ``notes``, statt sie zu verdecken. Er prüft selbst nichts
fachlich: Das macht der Vergleich.
"""

from __future__ import annotations

import json
import os
import re
import shlex
import shutil
import subprocess
import tempfile
from pathlib import Path

from .faelle import VERTRAG

# Münchner Fehlertexte -> Befundcodes des Vertrags. Heuristik über die deutschen
# Meldungen, weil die CLI (Stand f91c165) keine Fehlercodes ausgibt.
FEHLERTEXTE = (
    (re.compile(r"nicht zulässig"), "DECISION_NOT_ALLOWED"),
    (re.compile(r"keine (Sach)?[Ee]ntscheidung angegeben"), "ANSWER_MISSING"),
    (re.compile(r"enthält das Ersuchen mehrfach|Vorkommen in der Nachricht"), "ANSWER_MISMATCH"),
    (re.compile(r"mehrfach angegeben"), "REQUEST_REPEATED"),
    (re.compile(r"XJustiz-Version"), "VERSION_UNSUPPORTED"),
    (re.compile(r"Urkunde"), "DOCUMENT_MISSING"),
    (re.compile(r"keine Entscheidungszuordnung konfiguriert"), "REQUEST_UNSUPPORTED"),
    (re.compile(r"Grundstück"), "PARCEL_SCOPE_INVALID"),
)


# Feste Codes der erweiterten CLI -> Befundcodes des Vertrags. Codes, die der Vertrag
# selbst kennt, gehen unverändert durch; der Originalcode bleibt in ``sourceCode``.
CLI_CODES = {
    "ROLE_NUMBER_DUPLICATE": "ADDRESSEE_AMBIGUOUS",
    "PARTICIPANT_NUMBER_DUPLICATE": "ADDRESSEE_AMBIGUOUS",
    "ROLE_REFERENCE_UNKNOWN": "ADDRESSEE_UNKNOWN",
    "PARCEL_UNKNOWN": "PARCEL_SCOPE_INVALID",
    "PARCEL_DUPLICATE": "PARCEL_SCOPE_INVALID",
    "PARCEL_MISSING": "PARCEL_SCOPE_INVALID",
    "PARCEL_SCOPE_MIXED": "PARCEL_SCOPE_INVALID",
    "PARCEL_REQUEST_AMBIGUOUS": "PARCEL_SCOPE_INVALID",
}

VERTRAGSCODES = frozenset({
    "DOCUMENT_MISSING", "ANSWER_MISSING", "ANSWER_MISMATCH", "ANSWER_DUPLICATE", "REQUEST_INDEX_UNKNOWN",
    "DECISION_NOT_ALLOWED", "ADDRESSEE_AMBIGUOUS", "ADDRESSEE_UNKNOWN", "SCHEMA_INVALID",
    "REQUEST_REPEATED", "VERSION_UNSUPPORTED", "PARCEL_SCOPE_INVALID", "REQUEST_UNSUPPORTED", "OTHER",
})


def vertragscode(cli_code: str) -> str:
    code = CLI_CODES.get(cli_code, cli_code)
    return code if code in VERTRAGSCODES else "OTHER"


def befundcode(meldung: str) -> str:
    for muster, code in FEHLERTEXTE:
        if muster.search(meldung or ""):
            return code
    return "OTHER"


class CliFehler(RuntimeError):
    pass


class MuenchnerCli:
    def __init__(self, befehl: str, timeout: int = 120, modus: str = "basis", schema: Path | None = None):
        if modus not in ("basis", "erweitert"):
            raise ValueError(f"Unbekannter Modus {modus!r}")
        if modus == "erweitert" and schema is None:
            # --strict speichert ohne Schema nie eine Antwort; das wäre ein stiller Totalausfall.
            raise ValueError("Der Modus erweitert braucht --schema (XSD 3.6.2).")
        self.modus = modus
        self.schema = None if schema is None else Path(schema).resolve()
        self.befehl = shlex.split(befehl)
        # Die CLI läuft im Arbeitsordner des Falls: relative Programmpfade vorher auflösen.
        if self.befehl and os.sep in self.befehl[0] and not os.path.isabs(self.befehl[0]):
            self.befehl[0] = os.path.abspath(self.befehl[0])
        self.timeout = timeout

    def aufruf(self, argumente: list[str], arbeitsordner: Path) -> tuple[int, dict]:
        prozess = subprocess.run(
            [*self.befehl, "--json", *argumente],
            cwd=arbeitsordner, capture_output=True, timeout=self.timeout,
            env={**os.environ, "LC_ALL": os.environ.get("LC_ALL", "C.UTF-8")},
        )
        ausgabe = prozess.stdout.decode("utf-8", errors="replace").strip()
        try:
            return prozess.returncode, json.loads(ausgabe)
        except json.JSONDecodeError as fehler:
            raise CliFehler(
                f"Keine JSON-Ausgabe (Exit {prozess.returncode}): {ausgabe[:300]!r} "
                f"stderr={prozess.stderr.decode('utf-8', errors='replace')[:300]!r}"
            ) from fehler

    def version(self) -> str | None:
        try:
            prozess = subprocess.run([*self.befehl, "--version"], capture_output=True, timeout=self.timeout)
        except (OSError, subprocess.TimeoutExpired):
            return None
        text = prozess.stdout.decode("utf-8", errors="replace").strip()
        return text.splitlines()[-1] if text else None


def befunde(antwort: dict) -> list[dict]:
    """Befunde einer gescheiterten CLI-Antwort im Vertragsformat.

    Mit festen Codes (erweiterte CLI) wird jeder Code einzeln übernommen: der des Fehlers
    und die der Prüfbefunde. Ohne Codes bleibt nur die Abbildung über den Meldungstext.
    """

    fehler = antwort.get("error") or {}
    meldung = fehler.get("message") or ""
    details = "; ".join(f"{d.get('label')}: {d.get('value')}" for d in fehler.get("details") or [])
    validierung = antwort.get("validation") or {}
    pruefbefunde = validierung.get("findings") or []

    ergebnis: list[dict] = []
    if fehler.get("code"):
        eintrag = {"code": vertragscode(fehler["code"]), "sourceCode": fehler["code"], "message": meldung}
        if fehler.get("requestIndex") is not None:
            eintrag["requestIndex"] = fehler["requestIndex"]
        ergebnis.append(eintrag)
    for b in pruefbefunde:
        if b.get("code"):
            ergebnis.append({"code": vertragscode(b["code"]), "sourceCode": b["code"], "message": b.get("message", "")})
    if validierung.get("status") == "INVALID" and any(not b.get("code") for b in pruefbefunde):
        erste = next(b for b in pruefbefunde if not b.get("code"))
        ergebnis.append({"code": "SCHEMA_INVALID", "message": f"Zeile {erste.get('line')}: {erste.get('message')}"})
    if not fehler.get("code"):
        # Fehler ohne festen Code: über den Meldungstext abbilden; "OTHER" nur, wenn sonst nichts da ist.
        code = befundcode(meldung)
        if code != "OTHER" or not ergebnis:
            ergebnis.insert(0, {"code": code, "message": meldung + (f" ({details})" if details else "")})

    # Gleiche Codes nur einmal, Reihenfolge bleibt.
    gesehen, eindeutig = set(), []
    for b in ergebnis:
        schluessel = (b["code"], b.get("sourceCode"), b.get("requestIndex"))
        if schluessel not in gesehen:
            gesehen.add(schluessel)
            eindeutig.append(b)
    return eindeutig


def fall_beantworten(cli: MuenchnerCli, fall_ordner: Path, ziel: Path, version: str | None) -> dict:
    auswahl = json.loads((fall_ordner / "auswahl.json").read_text(encoding="utf-8"))
    ergebnis = {
        "contract": VERTRAG,
        "case": auswahl["case"],
        "producer": {"name": "eNoVA-Editor CLI (it@M, Fork)", "version": version},
        "status": None,
        "answerFile": None,
        "findings": [],
        "notes": [],
        "raw": {"mode": cli.modus},
    }
    erweitert = cli.modus == "erweitert"
    if not erweitert:
        ergebnis["notes"].append("Nachrichten-ID und Erstellungszeitpunkt sind im Basismodus nicht übergebbar.")

    if any("addressees" in e for e in auswahl["decisions"]):
        ergebnis["notes"].append(
            "Adressatenauswahl ist bei der Münchner CLI nicht vorgesehen und wurde ignoriert "
            "(Regel: alle Rollen 057, 072, 088, 168)."
        )

    ziel.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="enova-diff-") as tmp:
        arbeit = Path(tmp)
        ersuchen = arbeit / "ersuchen.xml"
        shutil.copyfile(fall_ordner / "ersuchen.xml", ersuchen)

        exit_check, check = cli.aufruf(["check", ersuchen.name], arbeit)
        ergebnis["raw"]["check"] = {"exit": exit_check, "status": check.get("status")}
        if check.get("status") != "ok":
            ergebnis["status"] = "REJECTED" if check.get("status") == "failed" else "ERROR"
            ergebnis["findings"] += befunde(check)
            return _schreiben(ziel, ergebnis)

        argumente = ["answer", ersuchen.name, "--file-number", auswahl["fileNumber"],
                     "--caseworker", auswahl["caseworker"], "--no-html"]
        if erweitert:
            argumente += ["--message-id", auswahl["messageId"], "--created-at", auswahl["createdAt"],
                          "--profile", "--strict", "--schema", str(cli.schema)]
        # Basis: Zuordnung über den Fragecode (CODE=ENTSCHEIDUNG), Reihenfolge wie gegeben.
        # Erweitert: Position führt, der Code dient der CLI nur zur Kontrolle (POSITION:CODE=ENTSCHEIDUNG).
        # Teilentscheidungen hängen die Grundstücke an (CODE=ENTSCHEIDUNG@1,2); ob die CLI sie kennt,
        # zeigt ihr Ergebnis.
        for entscheidung in auswahl["decisions"]:
            position = f"{entscheidung['requestIndex']}:" if erweitert else ""
            grundstuecke = entscheidung.get("parcels")
            umfang = "@" + ",".join(str(n) for n in grundstuecke) if grundstuecke else ""
            argumente += ["--decision",
                          f"{position}{entscheidung['requestCode']}={entscheidung['decisionCode']}{umfang}"]

        exit_answer, antwort = cli.aufruf(argumente, arbeit)
        ergebnis["raw"]["answer"] = {"exit": exit_answer, "status": antwort.get("status"),
                                     "validation": (antwort.get("validation") or {}).get("status")}

        if antwort.get("status") in ("ok", "partial") and antwort.get("answer"):
            shutil.copyfile(antwort["answer"], ziel / "antwort.xml")
            ergebnis["status"] = "ACCEPTED"
            ergebnis["answerFile"] = "antwort.xml"
        elif antwort.get("status") == "failed":
            ergebnis["status"] = "REJECTED"
            ergebnis["findings"] += befunde(antwort)
        else:
            ergebnis["status"] = "ERROR"
            ergebnis["findings"] += befunde(antwort)

    return _schreiben(ziel, ergebnis)


def _schreiben(ziel: Path, ergebnis: dict) -> dict:
    alt = ziel / "antwort.xml"
    if ergebnis["answerFile"] is None and alt.exists():
        alt.unlink()
    (ziel / "ergebnis.json").write_text(json.dumps(ergebnis, ensure_ascii=False, indent=2) + "\n",
                                        encoding="utf-8")
    return ergebnis


def alle_beantworten(befehl: str, faelle: Path, ausgabe: Path, modus: str = "basis",
                     schema: Path | None = None) -> list[dict]:
    cli = MuenchnerCli(befehl, modus=modus, schema=schema)
    version = cli.version()
    ergebnisse = []
    for fall_ordner in sorted(p for p in faelle.iterdir() if (p / "auswahl.json").exists()):
        try:
            ergebnisse.append(fall_beantworten(cli, fall_ordner, ausgabe / fall_ordner.name, version))
        except (CliFehler, subprocess.TimeoutExpired, OSError) as fehler:
            ergebnisse.append(_schreiben(ausgabe / fall_ordner.name, {
                "contract": VERTRAG, "case": fall_ordner.name,
                "producer": {"name": "eNoVA-Editor CLI (it@M, Fork)", "version": version},
                "status": "ERROR", "answerFile": None,
                "findings": [{"code": "OTHER", "message": str(fehler)}], "notes": [],
            }))
    return ergebnisse
