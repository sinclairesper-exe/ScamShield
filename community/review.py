"""
ScamShield community list – maintainer tool.

  python review.py id <type> <value>
      Shows the public code (hash) for a number / company / SEBI no. / RERA no.

  python review.py add <type> <value> "<label>" ["<note>"]
      Adds a confirmed scam (e.g. from a police or SEBI alert in the news) to verified_scams.json.

  python review.py review <firebase-export.json>
      Goes through the LIVE reports (Firebase console → Realtime Database → ⋮ → Export JSON),
      shows every item reported by at least 3 different users, and asks you to approve or skip it.
      Approved items go into verified_scams.json. Then upload that file to your GitHub repository.

Types: number, company, sebi, rera.
The rules here MUST match CommunityList.kt (normalize + idFor), or phones won't find the entries.
"""
import datetime
import hashlib
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
LIST = os.path.join(HERE, "verified_scams.json")
THRESHOLD = 3
COMPANY_FILLER = {"pvt", "private", "ltd", "limited", "llp", "the", "co", "company", "india"}


def _last10(s):
    d = re.sub(r"\D", "", s)
    return d[-10:] if len(d) >= 10 and any(ch != "0" for ch in d[-10:]) else ""


def normalize(typ, value):
    if typ == "number":
        t = value.strip()
        if any(ch.isalpha() for ch in t):
            return t.upper()
        n = ("+" if t.startswith("+") else "") + re.sub(r"\D", "", t)
        if n.startswith("+") and not n.startswith("+91"):
            return re.sub(r"\D", "", n)
        return _last10(n) or re.sub(r"\D", "", n)
    if typ == "company":
        s = re.sub(r"[^a-z0-9ऀ-ॿ]+", " ", value.lower())
        return " ".join(w for w in s.split(" ") if w and w not in COMPANY_FILLER)
    return "".join(ch for ch in value.upper() if ch.isalnum())


def id_for(typ, value):
    norm = normalize(typ, value)
    if not norm:
        return ""
    return typ[0] + "_" + hashlib.sha256(f"{typ}:{norm}".encode("utf-8")).hexdigest()[:24]


def load():
    if os.path.exists(LIST):
        with open(LIST, encoding="utf-8") as f:
            return json.load(f)
    return {"version": "", "entries": []}


def save(data):
    data["version"] = datetime.date.today().isoformat()
    with open(LIST, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
    print(f"Saved {len(data['entries'])} entries to {LIST}. Now upload it to GitHub.")


def add(typ, value, label, note=""):
    data = load()
    i = id_for(typ, value)
    if any(e["id"] == i for e in data["entries"]):
        print("Already in the list:", i)
        return data
    # Phone numbers are never written in plain text – only the code.
    data["entries"].append({"id": i, "type": typ, "label": label, "note": note,
                            "added": datetime.date.today().isoformat()})
    print("Added", i, "-", label)
    return data


def review(export_path):
    with open(export_path, encoding="utf-8") as f:
        db = json.load(f)
    reports, values = db.get("reports", {}) or {}, db.get("values", {}) or {}
    data = load()
    known = {e["id"] for e in data["entries"]}
    rows = []
    for i, r in reports.items():
        scam, wrong = len(r.get("scam", {}) or {}), len(r.get("wrong", {}) or {})
        if i not in known and scam >= THRESHOLD and scam > 2 * wrong:
            rows.append((scam, wrong, i, r.get("type", "?"), values.get(i, "?")))
    if not rows:
        print("Nothing new with", THRESHOLD, "or more reports.")
        return
    for scam, wrong, i, typ, value in sorted(rows, reverse=True):
        if id_for(typ, value) != i:
            print(f"Skipping {i}: stored value doesn't match its code (tampered or typo).")
            continue
        print(f"\n{typ}: {value}\n  {scam} scam reports, {wrong} 'not a scam' votes   [{i}]")
        print("  Check it first: cybercrime.gov.in suspect search, SEBI/RERA sites, news.")
        if input("  Add to reviewed list? (y/N) ").strip().lower() == "y":
            label = input("  Short label (no phone number), e.g. 'Fake police / digital arrest caller': ").strip()
            note = input("  Note (optional): ").strip()
            data["entries"].append({"id": i, "type": typ, "label": label or "Reported scam", "note": note,
                                    "added": datetime.date.today().isoformat(), "reports": scam})
    save(data)


if __name__ == "__main__":
    a = sys.argv[1:]
    if len(a) == 3 and a[0] == "id":
        print(id_for(a[1], a[2]), "  (normalized:", repr(normalize(a[1], a[2])) + ")")
    elif len(a) in (4, 5) and a[0] == "add":
        save(add(a[1], a[2], a[3], a[4] if len(a) == 5 else ""))
    elif len(a) == 2 and a[0] == "review":
        review(a[1])
    else:
        print(__doc__)
