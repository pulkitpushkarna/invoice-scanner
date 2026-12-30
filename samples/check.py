#!/usr/bin/env python3
"""Uploads the sample invoices to a running app and compares the answers with expected.json."""
import json
import pathlib
import subprocess
import sys
import time

FOLDER = pathlib.Path(__file__).resolve().parent
URL = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
TOKEN = subprocess.run([FOLDER.parent / "token.sh", URL], check=True, capture_output=True, text=True).stdout.strip()
ITEM_FIELDS = ("description", "quantity", "unitPrice", "amount")


def values(invoice, item_rows):
    """Flattens an invoice to one entry per value."""
    flat = {k: v for k, v in invoice.items() if k != "lineItems"}
    for i, row in enumerate(item_rows, 1):
        flat.update({f"item {i} {name}": value for name, value in zip(ITEM_FIELDS, row)})
    return flat


right = wrong = 0
for name, expected in json.loads((FOLDER / "expected.json").read_text()).items():
    start = time.time()
    answer = json.loads(subprocess.run(
        ["curl", "-sS", "-H", "@-", "-F", f"file=@{FOLDER / name}", f"{URL}/api/invoices"],
        input=f"Authorization: Bearer {TOKEN}".encode(), check=True, capture_output=True).stdout)
    print(f"\n{name}: {time.time() - start:.1f} s, {answer.get('sourceType')}, {answer['status']}, id {answer.get('id')}")
    if not answer.get("data"):
        print("  FAILED:", answer.get("detail"))
        wrong += 1
        continue
    for reason in answer["reviewReasons"]:
        print("  review:", reason)
    data = answer["data"]
    actual = values({"sourceType": answer["sourceType"], **data},
                    [[item[f] for f in ITEM_FIELDS] for item in data["lineItems"]])
    wanted = values(expected, expected["lineItems"])
    extra_items = {key for key in actual if key.startswith("item ")} - wanted.keys()
    for key in list(wanted) + sorted(extra_items):
        if actual.get(key) == wanted.get(key):
            right += 1
        else:
            wrong += 1
            print(f"  wrong: {key}: got {actual.get(key)!r}, expected {wanted.get(key)!r}")

print(f"\n{right} of {right + wrong} values correct")
sys.exit(1 if wrong else 0)
