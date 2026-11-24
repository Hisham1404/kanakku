"""Stop real SMS data from reaching Git (CLAUDE.md rule 8).

Reads the private corpus at private/corpus/bank-sms.jsonl (real messages, never
committed) and collects values that identify you or other people: reference and
account numbers, UPI IDs, masked account digits and payee names. Then it scans
every file Git tracks or could add, and reports any match.

Run it before every commit:

    python -I tools/leak_check.py

Exit code 0 means clean, 1 means a possible leak was found, 2 means a setup problem.
Public values that may appear in code, such as well-known merchant names or a
bank's printed helpline number, go in tools/leak-allowlist.txt, one per line.
Never put a person's name, a UPI ID of a person or an account number there.
Every name and alias in the bundled merchant dictionary
(parser/src/main/resources/merchants.json) counts as a public name in the same way,
but only as a name: never as a number, a UPI ID or account digits.
"""
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CORPUS = ROOT / "private" / "corpus" / "bank-sms.jsonl"
ALLOWLIST = ROOT / "tools" / "leak-allowlist.txt"
MERCHANT_DICTIONARY = ROOT / "parser" / "src" / "main" / "resources" / "merchants.json"
SKIP_SUFFIXES = {".jar", ".png", ".jpg", ".jpeg", ".webp", ".gif", ".ico", ".zip",
                 ".so", ".class", ".ttf", ".otf", ".keystore", ".jks"}

DIGIT_RUN = re.compile(r"\d{6,}")
VPA = re.compile(r"[a-z0-9][a-z0-9._\-]+@[a-z][a-z0-9]+", re.I)
# Masked account and card numbers: XX123, X1234, XXXXX123456, 4xxx1234, **1234,
# "ending 1234", "ending with 1234".
MASKED = [
    re.compile(r"(?i)(?<![a-z0-9])(?:x{1,}|\*{2,})(\d{3,6})(?!\d)"),
    re.compile(r"(?i)(?<!\d)\d(?:x{2,}|\*{2,})(\d{4})(?!\d)"),
    re.compile(r"(?i)\bending\s+(?:with\s+)?(?:xx)?(\d{4})(?!\d)"),
]
# A name of two or more words, for positions that also hold single words such as SELF or RENT.
# A word after the first may not be "at", which starts a place, not a name.
NAME_OF_TWO_WORDS = r"[A-Za-z][A-Za-z.'&-]*(?: (?!at\b)[A-Za-z.'&-]+)+?"
# Where payee and payer names sit in the real templates.
NAME_PATTERNS = [
    # SBI narrations: "has credit for NEFT*IFSC*UTR*NAME of Rs", "-NEFT*IFSC*UTR*NAME. Avl Bal",
    # "-MMT/IMPS/ref/remark/NAME. Avl Bal", "-UPI/DR/ref/NAME/" and "-Deposited by Cash by NAME at".
    # The remark is whatever the payer typed and may hold spaces, as in "House Rent".
    re.compile(r"\*(" + NAME_OF_TWO_WORDS + r")\*? of Rs"),
    re.compile(r"-(?:NEFT\*|MMT/).*?[*/](" + NAME_OF_TWO_WORDS + r")\*?\.? Avl Bal"),
    re.compile(r"\bUPI/(?:DR|CR)/\d+/(" + NAME_OF_TWO_WORDS + r")/"),
    re.compile(r"\bDeposited by Cash by (" + NAME_OF_TWO_WORDS + r")(?: at |\.? Avl Bal)"),
    # Federal: "sent via UPI on <date> at <time> to NAME.Ref:".
    re.compile(r"\bsent via UPI on .{0,40}? to (" + NAME_OF_TWO_WORDS + r")\.? ?Ref"),
    # Cards: "on <date> at MERCHANT. Avl Lmt" and "on <date> on MERCHANT. Avl Limit".
    re.compile(r"\bon \S+ (?:at|on) ([A-Za-z][A-Za-z0-9.'&-]*(?: (?!at\b)[A-Za-z0-9.'&*-]+)+?)\. Avl L"),
    re.compile(r"; ([^;.]{3,60}?) credited\."),
    re.compile(r"\bfrom ([A-Za-z][A-Za-z .'&-]{2,60}?)\.? ?(?:UPI:|\(UPI Ref|via UPI|\(Ref|Ref No)"),
    re.compile(r"\btrf to ([^.]{3,60}?) Refno"),
    re.compile(r"\btransfer from ([^.]{3,60}?) Ref No"),
    re.compile(r"^([A-Za-z][A-Za-z .'&-]{2,60}?) has requested (?:Rs|money)"),
    re.compile(r"\bto ([A-Za-z][A-Za-z0-9 .'&*-]{2,60}?) \(UPI Ref"),
    re.compile(r"\bvia UPI to ([^.]{3,60}?)\. Ref"),
    re.compile(r"\bthrough NEFT with UTR \S+ by ([^,]{3,60}?) ,"),
    re.compile(r"linked to mobile \S+?-([^()]{3,60}?) \(IMPS"),
    re.compile(r"^(?:Dear|Hi|Hey),? ([A-Za-z][A-Za-z .]{2,40}?),"),
    re.compile(r"\bnominated ([A-Za-z .]{3,40}?) in your"),
]
GENERIC_NAMES = {"customer", "sbi user", "upi user", "sbi upi user", "sbi customer", "user",
                 "there", "dear customer", "self"}


def load_allowlist() -> set[str]:
    if not ALLOWLIST.exists():
        return set()
    items = set()
    for line in ALLOWLIST.read_text(encoding="utf-8").splitlines():
        line = line.split("#", 1)[0].strip().lower()
        if line:
            items.add(line)
    return items


def load_dictionary_names() -> set[str]:
    """The names and aliases in the bundled merchant dictionary, in lower case.

    They count as public, like the lines of tools/leak-allowlist.txt, because the
    dictionary must hold only well-known businesses written from general knowledge:
    never a person, and never a name copied from the private corpus or its reports.
    Whatever is added there stops being reported here, so a name copied into the
    dictionary from your own messages would slip through this check unseen.
    """
    if not MERCHANT_DICTIONARY.exists():
        return set()
    data = json.loads(MERCHANT_DICTIONARY.read_text(encoding="utf-8"))
    items = set()
    for merchant in data.get("merchants", []):
        for text in [merchant.get("name", "")] + list(merchant.get("aliases", [])):
            text = " ".join(text.split()).lower()
            if text:
                items.add(text)
    return items


def collect_secrets(allow: set[str], allow_names: set[str]):
    """The real values in the corpus. allow is taken out of every kind; allow_names, which
    adds the dictionary's names to it, only out of the names."""
    digits, vpas, accounts, names = set(), set(), set(), set()
    with CORPUS.open(encoding="utf-8") as f:
        for line in f:
            body = json.loads(line)["body"]
            digits.update(DIGIT_RUN.findall(body))
            vpas.update(v.lower() for v in VPA.findall(body))
            for rx in MASKED:
                accounts.update(rx.findall(body))
            for rx in NAME_PATTERNS:
                for m in rx.findall(body):
                    name = re.sub(r"\s+", " ", m).strip(" .,-")
                    if len(name) >= 4 and name.lower() not in GENERIC_NAMES:
                        names.add(name.lower())
    digits -= allow
    vpas -= allow
    accounts -= allow
    names = {n for n in names if n not in allow_names}
    return digits, vpas, accounts, names


def candidate_files() -> list[Path]:
    out = subprocess.run(
        ["git", "-C", str(ROOT), "ls-files", "-z", "--cached", "--others", "--exclude-standard"],
        capture_output=True, check=True,
    ).stdout.decode("utf-8")
    files = []
    for rel in out.split("\0"):
        if not rel:
            continue
        p = ROOT / rel
        if p.is_file() and p.suffix.lower() not in SKIP_SUFFIXES and p.stat().st_size < 5_000_000:
            files.append(p)
    return files


def hide(value: str) -> str:
    return value if len(value) <= 3 else value[:2] + "…" + f"({len(value)} chars)"


def main() -> int:
    if not CORPUS.exists():
        print(f"No private corpus at {CORPUS.relative_to(ROOT)}; nothing to compare against.")
        return 0
    allow = load_allowlist()
    # The dictionary's names are public business names, so they count only against names.
    allow_names = allow | load_dictionary_names()
    digits, vpas, accounts, names = collect_secrets(allow, allow_names)
    name_rx = None
    if names:
        alternatives = "|".join(re.escape(n) for n in sorted(names, key=len, reverse=True))
        name_rx = re.compile(r"(?<![A-Za-z])(?:" + alternatives + r")(?![A-Za-z])", re.I)

    findings = []
    for path in candidate_files():
        rel = path.relative_to(ROOT).as_posix()
        if rel == "tools/leak-allowlist.txt":
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        for lineno, line in enumerate(text.splitlines(), 1):
            for m in DIGIT_RUN.finditer(line):
                if m.group() in digits:
                    findings.append((rel, lineno, "number from a real SMS", m.group()))
            for m in VPA.finditer(line):
                if m.group().lower() in vpas:
                    findings.append((rel, lineno, "UPI ID from a real SMS", m.group()))
            for rx in MASKED:
                for m in rx.finditer(line):
                    if m.group(1) in accounts:
                        findings.append((rel, lineno, "your account or card digits", m.group(0)))
            if name_rx:
                for m in name_rx.finditer(line):
                    if m.group().lower() not in allow_names:
                        findings.append((rel, lineno, "name from a real SMS", m.group()))

    print(f"Checked {len(candidate_files())} files against {len(digits)} numbers, {len(vpas)} UPI IDs, "
          f"{len(accounts)} account digit groups and {len(names)} names from the private corpus.")
    if not findings:
        print("Clean: no real SMS values found.")
        return 0
    for rel, lineno, kind, value in findings:
        print(f"{rel}:{lineno}: {kind}: {hide(value)}")
    print(f"\n{len(findings)} possible leak(s). Replace them with made-up values, or, only for public "
          f"values such as a well-known merchant, add them to tools/leak-allowlist.txt.")
    return 1


if __name__ == "__main__":
    sys.exit(main())
