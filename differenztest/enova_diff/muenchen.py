"""Adapter: lässt die Münchner CLI jeden Fall beantworten und schreibt das Ergebnis im Vertragsformat.

Die Münchner CLI kennt keine Zuordnung je Frage, keine Adressatenauswahl und
keine von außen übergebene Nachrichten-ID. Der Adapter übersetzt deshalb so
direkt wie möglich und vermerkt jede Lücke unter ``notes``, statt sie zu
verdecken. Er prüft selbst nichts fachlich: Das macht der Vergleich.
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
    (re.compile(r"mehrfach angegeben"), "REQUEST_REPEATED"),
    (re.compile(r"XJustiz-Version"), "VERSION_UNSUPPORTED"),
    (re.compile(r"Urkunde"), "DOCUMENT_MISSING"),
)


def befundcode(meldung: str) -> str:
    for muster, code in FEHLERTEXTE:
        if muster.search(meldung or ""):
            return code
    return "OTHER"


class CliFehler(RuntimeError):
    pass


class MuenchnerCli:
    def __init__(self, befehl: str, timeout: int = 120):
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


def _befund(antwort: dict) -> dict:
    fehler = antwort.get("error") or {}
    meldung = fehler.get("message") or ""
    details = "; ".join(f"{d.get('label')}: {d.get('value')}" for d in fehler.get("details") or [])
    return {"code": befundcode(meldung), "message": meldung + (f" ({details})" if details else "")}


def fall_beantworten(cli: MuenchnerCli, fall_ordner: Path, ziel: Path, version: str | None) -> dict:
    auswahl = json.loads((fall_ordner / "auswahl.json").read_text(encoding="utf-8"))
    ergebnis = {
        "contract": VERTRAG,
        "case": auswahl["case"],
        "producer": {"name": "eNoVA-Editor CLI (it@M, Fork)", "version": version},
        "status": None,
        "answerFile": None,
        "findings": [],
        "notes": [
            "Nachrichten-ID und Erstellungszeitpunkt sind bei der Münchner CLI nicht übergebbar.",
        ],
        "raw": {},
    }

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
            ergebnis["findings"].append(_befund(check))
            return _schreiben(ziel, ergebnis)

        # München adressiert Fragen über ihren Code. Position und Code der Auswahl werden
        # deshalb 1:1 als --decision CODE=ENTSCHEIDUNG weitergereicht, Reihenfolge wie gegeben.
        argumente = ["answer", ersuchen.name, "--file-number", auswahl["fileNumber"],
                     "--caseworker", auswahl["caseworker"], "--no-html"]
        for entscheidung in auswahl["decisions"]:
            argumente += ["--decision", f"{entscheidung['requestCode']}={entscheidung['decisionCode']}"]

        exit_answer, antwort = cli.aufruf(argumente, arbeit)
        ergebnis["raw"]["answer"] = {"exit": exit_answer, "status": antwort.get("status"),
                                     "validation": (antwort.get("validation") or {}).get("status")}

        if antwort.get("status") in ("ok", "partial") and antwort.get("answer"):
            shutil.copyfile(antwort["answer"], ziel / "antwort.xml")
            ergebnis["status"] = "ACCEPTED"
            ergebnis["answerFile"] = "antwort.xml"
        elif antwort.get("status") == "failed":
            ergebnis["status"] = "REJECTED"
            ergebnis["findings"].append(_befund(antwort))
        else:
            ergebnis["status"] = "ERROR"
            ergebnis["findings"].append(_befund(antwort))

    return _schreiben(ziel, ergebnis)


def _schreiben(ziel: Path, ergebnis: dict) -> dict:
    alt = ziel / "antwort.xml"
    if ergebnis["answerFile"] is None and alt.exists():
        alt.unlink()
    (ziel / "ergebnis.json").write_text(json.dumps(ergebnis, ensure_ascii=False, indent=2) + "\n",
                                        encoding="utf-8")
    return ergebnis


def alle_beantworten(befehl: str, faelle: Path, ausgabe: Path) -> list[dict]:
    cli = MuenchnerCli(befehl)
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
