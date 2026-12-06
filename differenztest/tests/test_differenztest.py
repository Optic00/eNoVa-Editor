"""Tests des Differenztests ohne Java: Generator, Projektion, Vergleich und Adapter (mit Ersatz-CLI).

Aufruf aus differenztest/: python3 -m unittest discover -s tests
"""

from __future__ import annotations

import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

HIER = Path(__file__).resolve().parent
WURZEL = HIER.parent
sys.path.insert(0, str(WURZEL))

from enova_diff import faelle, muenchen, vergleich  # noqa: E402
from enova_diff.projektion import STRENG, grundstuecke, projektion, unterschiede  # noqa: E402

BEISPIEL = HIER / "daten" / "antwort_T3_muenchen.xml"
T3_ERSUCHEN_ID = faelle.FAELLE[2].message_id


class Temp(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp = Path(self._tmp.name)

    def tearDown(self):
        self._tmp.cleanup()

    def abwandeln(self, alt: str, neu: str, name: str = "antwort.xml") -> Path:
        text = BEISPIEL.read_text(encoding="utf-8")
        self.assertIn(alt, text)
        pfad = self.tmp / name
        pfad.write_text(text.replace(alt, neu, 1), encoding="utf-8")
        return pfad


class FaelleTest(Temp):
    def test_eingecheckte_faelle_entsprechen_dem_generator(self):
        faelle.erzeugen(WURZEL.parent, self.tmp)
        for datei in sorted((WURZEL / "faelle").rglob("*")):
            if datei.is_file():
                neu = self.tmp / datei.relative_to(WURZEL / "faelle")
                self.assertEqual(datei.read_bytes(), neu.read_bytes(), f"{datei} ist veraltet: faelle neu erzeugen")

    def test_abwandlungen_greifen(self):
        faelle.erzeugen(WURZEL.parent, self.tmp)
        lesen = lambda fall: (self.tmp / fall / "ersuchen.xml").read_text(encoding="utf-8")  # noqa: E731
        self.assertNotIn("datenDerUrkunde", lesen("F1_ohne_urkunde"))
        self.assertIn("datenDerUrkunde", lesen("T1_018_001"))
        self.assertEqual(lesen("F6_rollennummer_doppelt").count("<tns:rollennummer>3</tns:rollennummer>"), 2)
        self.assertEqual(lesen("T4_018_doppelt").count("<code>018</code>"), 2)
        self.assertIn("PersonF", lesen("T5_mehrere_adressaten"))

    def test_nachrichten_ids_sind_eindeutig_und_stabil(self):
        ids = [f.message_id for f in faelle.FAELLE]
        self.assertEqual(len(ids), len(set(ids)))
        self.assertEqual(ids, [f.message_id for f in faelle.FAELLE])


class ProjektionTest(Temp):
    def test_beispiel_ist_ohne_formbefund(self):
        p = projektion(BEISPIEL, T3_ERSUCHEN_ID)
        self.assertEqual(p["befunde"], [])
        self.assertEqual([e["code"] for e in p["fach"]["entscheidungen"]], ["003", "005", "001"])
        self.assertEqual(p["fach"]["xjustizVersion"], "3.6.2")

    def test_systemabhaengige_felder_werden_nicht_verglichen(self):
        anders = self.abwandeln("04667e48-e478-4aec-bfb1-9526081824d2", "11111111-2222-4333-8444-555555555555")
        anders.write_text(anders.read_text(encoding="utf-8")
                          .replace("2026-12-06T12:36:53.960344107Z", "2027-01-01T08:00:00+01:00")
                          .replace("<tns:version>1.2.1-SNAPSHOT</tns:version>", "<tns:version>9</tns:version>"),
                          encoding="utf-8")
        a = projektion(BEISPIEL, T3_ERSUCHEN_ID)["fach"]
        b = projektion(anders, T3_ERSUCHEN_ID)["fach"]
        self.assertEqual(unterschiede(a, b, STRENG), [])

    def test_andere_entscheidung_ist_fachunterschied(self):
        text = BEISPIEL.read_text(encoding="utf-8")
        letzte = text.rfind("<code>001</code>", 0, text.find("datenDerUrkunde"))
        pfad = self.tmp / "antwort.xml"
        pfad.write_text(text[:letzte] + "<code>003</code>" + text[letzte + 16:], encoding="utf-8")
        diff = unterschiede(projektion(BEISPIEL)["fach"], projektion(pfad)["fach"], STRENG)
        self.assertEqual([d["field"] for d in diff], ["entscheidungen[3].code"])

    def test_unbekannter_adressat_und_falscher_bezug(self):
        pfad = self.abwandeln("<tns:ref.rollennummer>4</tns:ref.rollennummer>\n            </tns:adressatDer",
                              "<tns:ref.rollennummer>9</tns:ref.rollennummer>\n            </tns:adressatDer")
        codes = [b["code"] for b in projektion(pfad, "anderes-ersuchen")["befunde"]]
        self.assertIn("ADDRESSEE_UNKNOWN", codes)
        self.assertIn("FORM_REFERENCE", codes)


def _ergebnis(ordner: Path, fall: str, status: str, befunde=(), antwort: Path | None = None) -> None:
    ziel = ordner / fall
    ziel.mkdir(parents=True)
    if antwort is not None:
        shutil.copyfile(antwort, ziel / "antwort.xml")
    (ziel / "ergebnis.json").write_text(json.dumps({
        "contract": faelle.VERTRAG, "case": fall, "status": status,
        "answerFile": "antwort.xml" if antwort else None,
        "findings": [{"code": c, "message": c} for c in befunde],
    }), encoding="utf-8")


class VergleichTest(Temp):
    def setUp(self):
        super().setUp()
        faelle.erzeugen(WURZEL.parent, self.tmp / "alle")
        self.faelle = self.tmp / "faelle"
        for fall in ("T3_mehrfrage", "F4_entscheidung_unzulaessig", "F6_rollennummer_doppelt"):
            shutil.copytree(self.tmp / "alle" / fall, self.faelle / fall)

    def test_gleiche_ergebnisse_sind_ok_und_bekannte_luecke_bleibt_gruen(self):
        for seite in ("portal", "muenchen"):
            _ergebnis(self.tmp / seite, "T3_mehrfrage", "ACCEPTED", antwort=BEISPIEL)
            _ergebnis(self.tmp / seite, "F4_entscheidung_unzulaessig", "REJECTED", ["DECISION_NOT_ALLOWED"])
        _ergebnis(self.tmp / "portal", "F6_rollennummer_doppelt", "REJECTED", ["ADDRESSEE_AMBIGUOUS"])
        _ergebnis(self.tmp / "muenchen", "F6_rollennummer_doppelt", "ACCEPTED", antwort=BEISPIEL)
        bekannt = self.tmp / "bekannt.json"
        bekannt.write_text(json.dumps({"knownGaps": [
            {"case": "F6_rollennummer_doppelt", "side": "muenchen", "status": "ACCEPTED",
             "reason": "keine Prüfung"}]}))

        ergebnisse = vergleich.vergleichen(self.faelle, ("portal", self.tmp / "portal"),
                                           ("muenchen", self.tmp / "muenchen"), bekannt=bekannt)
        bewertung = {e.fall: e.bewertung for e in ergebnisse}
        self.assertEqual(bewertung, {"T3_mehrfrage": "OK", "F4_entscheidung_unzulaessig": "OK",
                                     "F6_rollennummer_doppelt": "BEKANNT"})

    def test_geschlossene_luecke_wird_gemeldet(self):
        _ergebnis(self.tmp / "muenchen", "F4_entscheidung_unzulaessig", "REJECTED", ["DECISION_NOT_ALLOWED"])
        bekannt = self.tmp / "bekannt.json"
        bekannt.write_text(json.dumps({"knownGaps": [
            {"case": "F4_entscheidung_unzulaessig", "side": "muenchen", "status": "ACCEPTED",
             "reason": "alt"}]}))
        ergebnisse = vergleich.vergleichen(self.faelle, ("muenchen", self.tmp / "muenchen"), None, bekannt=bekannt)
        f4 = next(e for e in ergebnisse if e.fall == "F4_entscheidung_unzulaessig")
        self.assertEqual(f4.bewertung, "OK")
        self.assertIn("geschlossen", vergleich.bericht_markdown(ergebnisse, "muenchen", None))

    def test_technischer_fehler_ist_keine_bekannte_luecke(self):
        _ergebnis(self.tmp / "muenchen", "F6_rollennummer_doppelt", "ERROR", ["OTHER"])
        bekannt = self.tmp / "bekannt.json"
        bekannt.write_text(json.dumps({"knownGaps": [
            {"case": "F6_rollennummer_doppelt", "side": "muenchen", "status": "ACCEPTED", "reason": "x"}]}))
        ergebnisse = vergleich.vergleichen(self.faelle, ("muenchen", self.tmp / "muenchen"), None, bekannt=bekannt)
        f6 = next(e for e in ergebnisse if e.fall == "F6_rollennummer_doppelt")
        self.assertEqual(f6.bewertung, "ABWEICHUNG")

    def test_portal_weicht_vom_soll_ab(self):
        _ergebnis(self.tmp / "portal", "F4_entscheidung_unzulaessig", "ACCEPTED", antwort=BEISPIEL)
        ergebnisse = vergleich.vergleichen(self.faelle, ("portal", self.tmp / "portal"), None)
        bewertung = {e.fall: e.bewertung for e in ergebnisse}
        self.assertEqual(bewertung["F4_entscheidung_unzulaessig"], "ABWEICHUNG")
        self.assertEqual(bewertung["T3_mehrfrage"], "ABWEICHUNG")  # kein Ergebnis geliefert

    def test_vertragsverletzung_wird_gemeldet(self):
        ziel = self.tmp / "portal" / "T3_mehrfrage"
        ziel.mkdir(parents=True)
        (ziel / "ergebnis.json").write_text(json.dumps({"contract": "x", "case": "T3_mehrfrage"}))
        with self.assertRaises(vergleich.VertragsFehler):
            vergleich.vergleichen(self.faelle, ("portal", self.tmp / "portal"), None)


class SchemaTest(Temp):
    def test_auswahl_und_ergebnisse_passen_zum_json_schema(self):
        try:
            from jsonschema import Draft202012Validator
        except ImportError:
            self.skipTest("jsonschema nicht installiert")
        auswahl = Draft202012Validator(json.loads((WURZEL / "schema" / "auswahl.schema.json").read_text()))
        ergebnis = Draft202012Validator(json.loads((WURZEL / "schema" / "ergebnis.schema.json").read_text()))
        for datei in (WURZEL / "faelle").glob("*/auswahl.json"):
            auswahl.validate(json.loads(datei.read_text(encoding="utf-8")))
        _ergebnis(self.tmp, "F4_entscheidung_unzulaessig", "REJECTED", ["DECISION_NOT_ALLOWED"])
        ergebnis.validate(json.loads((self.tmp / "F4_entscheidung_unzulaessig" / "ergebnis.json").read_text()))


ERSATZ_CLI = r'''
import json, os, shutil, sys
args = sys.argv[1:]
assert args[0] == "--json", args
if args[1] == "check":
    print(json.dumps({"command": "check", "status": "ok"}))
    sys.exit(0)
decisions = [args[i + 1] for i, a in enumerate(args) if a == "--decision"]
if "018=005" in decisions:
    print(json.dumps({"command": "answer", "status": "failed", "error": {
        "message": "Die Sachentscheidung ist für das Ersuchen nicht zulässig.",
        "details": [{"label": "Request-Code", "value": "018"}]}}))
    sys.exit(1)
shutil.copyfile(BEISPIEL, "antwort.xml")
print(json.dumps({"command": "answer", "status": "ok", "answer": os.path.abspath("antwort.xml"),
                  "validation": {"status": "NOT_CHECKED"}}))
'''


class AdapterTest(Temp):
    def test_ersatz_cli_wird_ins_vertragsformat_uebersetzt(self):
        skript = self.tmp / "ersatz_cli.py"
        skript.write_text(f"BEISPIEL = {str(BEISPIEL)!r}\n" + ERSATZ_CLI, encoding="utf-8")
        faelle.erzeugen(WURZEL.parent, self.tmp / "faelle")
        befehl = f"{sys.executable} -I {skript}"
        cli = muenchen.MuenchnerCli(befehl)

        ok = muenchen.fall_beantworten(cli, self.tmp / "faelle" / "T3_mehrfrage", self.tmp / "aus" / "T3", "test")
        self.assertEqual(ok["status"], "ACCEPTED")
        self.assertTrue((self.tmp / "aus" / "T3" / "antwort.xml").exists())

        ab = muenchen.fall_beantworten(cli, self.tmp / "faelle" / "F4_entscheidung_unzulaessig",
                                       self.tmp / "aus" / "F4", "test")
        self.assertEqual((ab["status"], ab["findings"][0]["code"]), ("REJECTED", "DECISION_NOT_ALLOWED"))

        adr = muenchen.fall_beantworten(cli, self.tmp / "faelle" / "F7_adressat_unbekannt",
                                        self.tmp / "aus" / "F7", "test")
        self.assertTrue(any("Adressatenauswahl" in n for n in adr["notes"]))

    def test_erweiterter_modus_uebergibt_positionen_und_id(self):
        protokoll = self.tmp / "aufrufe.txt"
        skript = self.tmp / "ersatz_cli_erweitert.py"
        skript.write_text(f"PROTOKOLL = {str(protokoll)!r}\n" + ERSATZ_CLI_ERWEITERT, encoding="utf-8")
        faelle.erzeugen(WURZEL.parent, self.tmp / "faelle")
        xsd = self.tmp / "schema.xsd"
        xsd.write_text("<schema/>", encoding="utf-8")
        cli = muenchen.MuenchnerCli(f"{sys.executable} -I {skript}", modus="erweitert", schema=xsd)

        ab = muenchen.fall_beantworten(cli, self.tmp / "faelle" / "F6_rollennummer_doppelt",
                                       self.tmp / "aus" / "F6", "test")
        self.assertEqual(ab["status"], "REJECTED")
        self.assertEqual([(b["code"], b.get("sourceCode")) for b in ab["findings"]],
                         [("ADDRESSEE_AMBIGUOUS", "ROLE_NUMBER_DUPLICATE")])

        aufruf = protokoll.read_text(encoding="utf-8").split("\0")
        self.assertIn("1:018=001", aufruf)
        self.assertIn("--strict", aufruf)
        self.assertEqual(aufruf[aufruf.index("--message-id") + 1], faelle.FAELLE[10].answer_message_id)
        self.assertFalse(any("Basismodus" in n for n in ab["notes"]))

    def test_teilentscheidungen_gehen_mit_grundstuecken_an_die_cli(self):
        protokoll = self.tmp / "aufrufe.txt"
        skript = self.tmp / "ersatz_cli_erweitert.py"
        skript.write_text(f"PROTOKOLL = {str(protokoll)!r}\n" + ERSATZ_CLI_ERWEITERT, encoding="utf-8")
        faelle.erzeugen(WURZEL.parent, self.tmp / "faelle")
        xsd = self.tmp / "schema.xsd"
        xsd.write_text("<schema/>", encoding="utf-8")
        cli = muenchen.MuenchnerCli(f"{sys.executable} -I {skript}", modus="erweitert", schema=xsd)

        muenchen.fall_beantworten(cli, self.tmp / "faelle" / "T6_teilentscheidung", self.tmp / "aus" / "T6", "test")

        aufruf = protokoll.read_text(encoding="utf-8").split("\0")
        entscheidungen = [aufruf[i + 1] for i, a in enumerate(aufruf) if a == "--decision"]
        self.assertEqual(entscheidungen, ["1:004=005@1", "1:004=031@2", "2:018=001"])

    def test_erweiterter_modus_braucht_schema(self):
        with self.assertRaises(ValueError):
            muenchen.MuenchnerCli("cli", modus="erweitert")

    def test_befunde_mit_festen_codes(self):
        antwort = {"status": "failed",
                   "error": {"message": "abgelehnt", "code": "ANSWER_MISMATCH", "requestIndex": 3},
                   "validation": {"status": "INVALID", "findings": [
                       {"message": "cvc-complex-type", "line": 7, "code": None},
                       {"message": "Rolle 9", "code": "ROLE_REFERENCE_UNKNOWN"}]}}
        self.assertEqual([(b["code"], b.get("requestIndex")) for b in muenchen.befunde(antwort)],
                         [("ANSWER_MISMATCH", 3), ("ADDRESSEE_UNKNOWN", None), ("SCHEMA_INVALID", None)])
        ohne_code = {"error": {"message": "Die Sachentscheidung ist für das Ersuchen nicht zulässig."},
                     "validation": {"findings": []}}
        self.assertEqual([b["code"] for b in muenchen.befunde(ohne_code)], ["DECISION_NOT_ALLOWED"])
        self.assertEqual(muenchen.vertragscode("ATTACHMENT_HASH"), "OTHER")
        self.assertEqual(muenchen.vertragscode("PARCEL_MISSING"), "PARCEL_SCOPE_INVALID")

    def test_fehlertexte(self):
        self.assertEqual(muenchen.befundcode("Das Ersuchen ist in der Antwort mehrfach angegeben."),
                         "REQUEST_REPEATED")
        self.assertEqual(muenchen.befundcode("Für die Antwort ist keine Sachentscheidung angegeben."),
                         "ANSWER_MISSING")
        self.assertEqual(muenchen.befundcode("Die Nachricht verwendet XJustiz-Version „4.1.0“."),
                         "VERSION_UNSUPPORTED")
        self.assertEqual(muenchen.befundcode("Die Nachricht enthält das Ersuchen mehrfach. Geben Sie je "
                                             "Vorkommen ein --decision an"), "ANSWER_MISMATCH")
        self.assertEqual(muenchen.befundcode("Für das Ersuchen ist keine Entscheidungszuordnung konfiguriert."),
                         "REQUEST_UNSUPPORTED")
        self.assertEqual(muenchen.befundcode("Die Teilentscheidungen zu einem Ersuchen decken nicht alle "
                                             "Grundstücke ab."), "PARCEL_SCOPE_INVALID")
        self.assertEqual(muenchen.befundcode("irgendwas"), "OTHER")

    def test_grundstuecke_aus_dem_hinweis(self):
        self.assertEqual(grundstuecke("Antwort auf die Frage: X (004); gilt für Grundstück 2: Musterstraße 2, "
                                      "00000 Teststadt; Grundstück 1: Musterstraße 1"), [1, 2])
        self.assertEqual(grundstuecke("Sachentscheidung zum Ersuchen: X (004)\nGilt für: Grundstück 1: "
                                      "Musterstraße 1, 00000 Teststadt; Gemarkung 1 · Flst. 2"), [1])
        self.assertEqual(grundstuecke("Antwort auf die Frage: X (018), Ersuchen 2: Grundstück 3: Hinweis"), [])
        self.assertEqual(grundstuecke(None), [])


ERSATZ_CLI_ERWEITERT = r'''
import json, sys
args = sys.argv[1:]
if args[1] == "check":
    print(json.dumps({"command": "check", "status": "ok"}))
    sys.exit(0)
open(PROTOKOLL, "w", encoding="utf-8").write("\0".join(args))
print(json.dumps({"command": "answer", "status": "failed",
                  "error": {"message": "Die Antwort hat die Prüfung nicht bestanden."},
                  "validation": {"status": "INVALID", "findings": [
                      {"message": "Rollennummer 3 doppelt", "code": "ROLE_NUMBER_DUPLICATE"}]}}))
sys.exit(2)
'''


if __name__ == "__main__":
    unittest.main()
