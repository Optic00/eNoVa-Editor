"""Kommandozeile des Differenztests. Aufruf aus dem Ordner differenztest/: python3 -m enova_diff …"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from . import faelle as faelle_modul
from . import muenchen, vergleich

HIER = Path(__file__).resolve().parent.parent
REPO = HIER.parent


def _seite(text: str) -> tuple[str, Path]:
    name, _, pfad = text.partition("=")
    if not pfad:
        raise argparse.ArgumentTypeError("Form NAME=ORDNER, zum Beispiel portal=ergebnisse/portal")
    return name, Path(pfad)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="enova_diff", description="Differenztest eNoVA 2900003")
    unter = parser.add_subparsers(dest="befehl", required=True)

    p = unter.add_parser("faelle", help="synthetische Fälle neu erzeugen")
    p.add_argument("--repo", type=Path, default=REPO, help="Repository mit demo-output/")
    p.add_argument("--ziel", type=Path, default=HIER / "faelle")

    p = unter.add_parser("muenchen", help="alle Fälle mit der Münchner CLI beantworten")
    p.add_argument("--cli", required=True, help='Befehl der CLI, z. B. "/opt/enova/eNoVA-editor-cli.sh"')
    p.add_argument("--faelle", type=Path, default=HIER / "faelle")
    p.add_argument("--ausgabe", type=Path, default=HIER / "ergebnisse" / "muenchen")
    p.add_argument("--modus", choices=("basis", "erweitert"), default="basis",
                   help="basis: refactor/javafx-free-core; erweitert: feature/portal-gaps "
                        "(Positionen, Nachrichten-ID, --strict --profile --schema, Fehlercodes)")
    p.add_argument("--schema", type=Path, help="XSD 3.6.2 für den Modus erweitert")

    p = unter.add_parser("vergleich", help="Ergebnisordner gegen Soll und gegeneinander vergleichen")
    p.add_argument("a", type=_seite, help="NAME=ORDNER, z. B. portal=ergebnisse/portal")
    p.add_argument("b", type=_seite, nargs="?", help="NAME=ORDNER der Gegenseite (optional)")
    p.add_argument("--faelle", type=Path, default=HIER / "faelle")
    p.add_argument("--xsd", type=Path, help="XJustiz-Schema für die Antworten (braucht lxml)")
    p.add_argument("--bekannt", type=Path, default=HIER / "bekannte-luecken" / "refactor-javafx-free-core.json",
                   help="bekannte Lücken passend zum geprüften Stand, siehe bekannte-luecken/")
    p.add_argument("--bericht", type=Path, help="Markdown-Bericht schreiben")
    p.add_argument("--json", type=Path, help="Maschinenlesbares Ergebnis schreiben")

    args = parser.parse_args(argv)

    if args.befehl == "faelle":
        for ordner in faelle_modul.erzeugen(args.repo, args.ziel):
            print(ordner)
        return 0

    if args.befehl == "muenchen":
        try:
            ergebnisse = muenchen.alle_beantworten(args.cli, args.faelle, args.ausgabe, args.modus, args.schema)
        except ValueError as fehler:
            parser.error(str(fehler))
        for e in ergebnisse:
            codes = ",".join(b["code"] for b in e["findings"])
            print(f"{e['case']:<36} {e['status']:<9} {codes}")
        return 0

    try:
        ergebnisse = vergleich.vergleichen(args.faelle, args.a, args.b, args.xsd, args.bekannt)
    except vergleich.VertragsFehler as fehler:
        print(f"Vertrag verletzt: {fehler}", file=sys.stderr)
        return 2

    bericht = vergleich.bericht_markdown(ergebnisse, args.a[0], args.b[0] if args.b else None)
    if args.bericht:
        args.bericht.parent.mkdir(parents=True, exist_ok=True)
        args.bericht.write_text(bericht, encoding="utf-8")
    if args.json:
        args.json.parent.mkdir(parents=True, exist_ok=True)
        args.json.write_text(json.dumps([e.als_json() for e in ergebnisse], ensure_ascii=False, indent=2) + "\n",
                             encoding="utf-8")
    print(bericht)
    return 1 if any(e.bewertung == "ABWEICHUNG" for e in ergebnisse) else 0


if __name__ == "__main__":
    sys.exit(main())
