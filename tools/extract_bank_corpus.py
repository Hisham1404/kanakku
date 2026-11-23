"""Copy received SMS from bank and card senders out of an SMS Backup & Restore XML file
into a JSON Lines file. Personal messages and other senders are skipped.

Usage, from D:\\Finance:
    python -I -X utf8 tools/extract_bank_corpus.py <backup.xml> private/corpus/bank-sms.jsonl

The output holds real messages, so it must stay inside D:\\Finance\\private, which Git ignores.
:parser:test reads it to check the parser against real messages.

BANK lists the bank codes inside sender IDs. When SenderIds in parser/.../Banks.kt learns a new
code, add it here too, or the corpus will leave that sender's messages out. FEDOTP is here so the
tests can check that OTPs are dropped.
"""
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

PRIVATE = Path(__file__).resolve().parent.parent / "private"

BANK = re.compile(r"ICICI|SBIUPI|CBSSBI|ATMSBI|SBIINB|SBIPSG|SBIBNK|SBIRWZ|SBIOTP|SBIISD|SBIEIS|SBIGEN|SBICMP|SBIDGT|SBYONO|"
                  r"SLCEIT|SLCBNK|SLICE|JTEDGE|ONJPTR|MYJPTR|JUPTER|CSBBNK|FEDBNK|FEDOTP")


def main(src: str, out: str) -> None:
    # The output is real SMS: refuse any place outside private/, which Git ignores.
    if PRIVATE not in Path(out).resolve().parents:
        sys.exit(f"refusing to write real messages outside {PRIVATE}: {out}")
    Path(out).parent.mkdir(parents=True, exist_ok=True)
    n = 0
    with open(out, "w", encoding="utf-8") as f:
        for _, el in ET.iterparse(src, events=("end",)):
            if el.tag == "sms":
                addr = (el.get("address") or "").strip()
                # type 1 is a received message; 2 would be one the phone sent.
                if el.get("type") == "1" and BANK.search(addr.upper()):
                    f.write(json.dumps({
                        "sender": addr,
                        "date": int(el.get("date") or 0),
                        "dateSent": int(el.get("date_sent") or 0),
                        "subId": el.get("sub_id"),
                        "body": el.get("body") or "",
                    }, ensure_ascii=False) + "\n")
                    n += 1
            if el.tag in ("sms", "mms"):
                el.clear()  # free each message once read; backups can be large
    print(f"wrote {n} messages to {out}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
