#!/usr/bin/env python3
"""Runs the access-control scenarios 1–11 (Lab 2 + Lab 3) against the Firestore rules.

Real REST calls with real user ID tokens (no admin rights), so Security Rules apply.

Local emulators (default when FIRESTORE_EMULATOR_HOST is set, e.g. inside `firebase emulators:exec`):
  uses the seed users alice@caughtu.test / bob@caughtu.test from emulator-data/.
Cloud project: credentials come from the environment, never the repo:
  RULES_A_EMAIL / RULES_A_PASSWORD   user A (owns the test record)
  RULES_B_EMAIL / RULES_B_PASSWORD   user B (a different user)

Usage:
  firebase emulators:exec --import=./emulator-data "python3 scripts/rules_scenarios.py"
  python3 scripts/rules_scenarios.py        # cloud, with the RULES_* variables set
Prints a Markdown results table, exit 1 on any mismatch.
"""
import json, os, sys, time, urllib.request, urllib.error

PROJECT = "caughtu-se7team"
API_KEY = json.load(open(os.path.join(os.path.dirname(__file__), "..", "app", "google-services.json")))["client"][0]["api_key"][0]["current_key"]
DB = f"projects/{PROJECT}/databases/(default)/documents"
EMULATOR = os.environ.get("FIRESTORE_EMULATOR_HOST")
if EMULATOR:
    BASE = f"http://{EMULATOR}/v1/{DB}"
    AUTH = f"http://{os.environ.get('FIREBASE_AUTH_EMULATOR_HOST', '127.0.0.1:9099')}/identitytoolkit.googleapis.com"
    os.environ.setdefault("RULES_A_EMAIL", "alice@caughtu.test"); os.environ.setdefault("RULES_A_PASSWORD", "test1234")
    os.environ.setdefault("RULES_B_EMAIL", "bob@caughtu.test"); os.environ.setdefault("RULES_B_PASSWORD", "test1234")
else:
    BASE = f"https://firestore.googleapis.com/v1/{DB}"
    AUTH = "https://identitytoolkit.googleapis.com"


def http(method, url, token=None, body=None):
    req = urllib.request.Request(url, method=method, data=json.dumps(body).encode() if body is not None else None)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(req) as r:
            return r.status, json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read() or b"{}")


def sign_in(prefix):
    status, data = http("POST", f"{AUTH}/v1/accounts:signInWithPassword?key={API_KEY}",
                        body={"email": os.environ[f"{prefix}_EMAIL"], "password": os.environ[f"{prefix}_PASSWORD"], "returnSecureToken": True})
    if status != 200:
        sys.exit(f"sign-in failed for {prefix}: {data}")
    return data["idToken"], data["localId"]


def fields(owner, nfb=25, following=150, status="pending", label=None):
    return {
        "ownerId": {"stringValue": owner}, "label": {"stringValue": label or "Rules test " + os.urandom(3).hex()},
        "note": {"stringValue": ""}, "status": {"stringValue": status},
        "typeId": {"stringValue": "weekly"}, "typeName": {"stringValue": "Weekly check"},
        "exportedAt": {"timestampValue": "2026-11-01T00:00:00Z"},
        "followerCount": {"integerValue": "120"}, "followingCount": {"integerValue": str(following)},
        "notFollowingBackCount": {"integerValue": str(nfb)},
    }


def commit(token, doc_path, flds, mask=None, create=True):
    write = {"update": {"name": f"{DB}/{doc_path}", "fields": flds},
             "updateTransforms": [{"fieldPath": "updatedAt", "setToServerValue": "REQUEST_TIME"}]}
    if create:
        write["updateTransforms"].append({"fieldPath": "createdAt", "setToServerValue": "REQUEST_TIME"})
        write["currentDocument"] = {"exists": False}
    else:
        write["updateMask"] = {"fieldPaths": mask}
        write["currentDocument"] = {"exists": True}
    return http("POST", f"{BASE}:commit", token, {"writes": [write]})[0]


def wait_for_server_decision(token, doc, seconds=20):
    """Polls until the Cloud Function has replaced 'pending' (needs the Functions emulator)."""
    status = "pending"
    for _ in range(seconds * 2):
        status = http("GET", f"{BASE}/snapshots/{doc}", token)[1].get("fields", {}).get("status", {}).get("stringValue")
        if status != "pending":
            break
        time.sleep(0.5)
    return status


def new_id():
    return "rules-" + os.urandom(6).hex()


def main():
    a_tok, a_uid = sign_in("RULES_A")
    b_tok, b_uid = sign_in("RULES_B")

    # Setup: user A creates a valid record through the rules (also proves valid writes pass).
    rec = new_id()
    setup = commit(a_tok, f"snapshots/{rec}", fields(a_uid))
    rows = [("0", "Setup – A creates a valid record (control)", "Allowed", setup)]

    rows += [
        ("1", "Read own record", "Allowed", http("GET", f"{BASE}/snapshots/{rec}", a_tok)[0]),
        ("2", "Read the same record as a different user", "Denied", http("GET", f"{BASE}/snapshots/{rec}", b_tok)[0]),
        ("3", "Read without being signed in", "Denied", http("GET", f"{BASE}/snapshots/{rec}")[0]),
        ("4", "Create a record whose owner id is another user", "Denied", commit(a_tok, f"snapshots/{new_id()}", fields(b_uid))),
        ("5", "Create a record breaking the logical rule (notFollowingBack 200 > following 150)", "Denied",
         commit(a_tok, f"snapshots/{new_id()}", fields(a_uid, nfb=200, following=150))),
        ("6", "Update own record, changing its owner id", "Denied",
         commit(a_tok, f"snapshots/{rec}", {"ownerId": {"stringValue": b_uid}}, mask=["ownerId"], create=False)),
        ("7", "Create a record in the reference collection", "Denied",
         http("PATCH", f"{BASE}/snapshotTypes/{new_id()}", a_tok, {"fields": {"name": {"stringValue": "Hacked"}}})[0]),
        ("8", "Read a reference record as a signed-in user", "Allowed", http("GET", f"{BASE}/snapshotTypes/weekly", a_tok)[0]),
    ]
    # Control for 6: the same kind of update without touching ownerId is allowed (label change → pending).
    rows.append(("6b", "Update own record, changing the label and setting pending (control)", "Allowed",
                 commit(a_tok, f"snapshots/{rec}", {"label": {"stringValue": "Rules test edited " + os.urandom(3).hex()},
                                                     "status": {"stringValue": "pending"}}, mask=["label", "status"], create=False)))

    # Lab 3 – status workflow (R5).
    rows.append(("9", "Create a record with status confirmed", "Denied",
                 commit(a_tok, f"snapshots/{new_id()}", fields(a_uid, status="confirmed"))))
    pend = new_id()
    commit(a_tok, f"snapshots/{pend}", fields(a_uid))
    rows.append(("10", "Update own record from pending to confirmed", "Denied",
                 commit(a_tok, f"snapshots/{pend}", {"status": {"stringValue": "confirmed"}}, mask=["status"], create=False)))
    status = wait_for_server_decision(a_tok, pend)  # the Cloud Function confirms it
    rows.append(("11", f"Change a key field (label) of a confirmed record and keep it confirmed [record is {status}]", "Denied",
                 commit(a_tok, f"snapshots/{pend}", {"label": {"stringValue": "Renamed " + os.urandom(3).hex()},
                                                      "status": {"stringValue": "confirmed"}}, mask=["label", "status"], create=False)))
    rows.append(("11b", "Same label change, resetting status to pending (control)", "Allowed",
                 commit(a_tok, f"snapshots/{pend}", {"label": {"stringValue": "Renamed " + os.urandom(3).hex()},
                                                      "status": {"stringValue": "pending"}}, mask=["label", "status"], create=False)))
    rows.append(("12", "Write rejectReason from the client", "Denied",
                 commit(a_tok, f"snapshots/{pend}", {"rejectReason": {"stringValue": "fake"}}, mask=["rejectReason"], create=False)))
    rows.append(("13", "Set an unknown status value", "Denied",
                 commit(a_tok, f"snapshots/{pend}", {"status": {"stringValue": "approved"}}, mask=["status"], create=False)))
    http("DELETE", f"{BASE}/snapshots/{pend}", a_tok)

    # Cleanup: A deletes the test record (owner delete is allowed).
    cleanup = http("DELETE", f"{BASE}/snapshots/{rec}", a_tok)[0]
    rows.append(("D", "Delete own record (cleanup)", "Allowed", cleanup))

    ok = True
    print("| # | Scenario | Expected | HTTP | Result |\n|---|---|---|---|---|")
    for n, name, expected, status in rows:
        got = "Allowed" if status == 200 else "Denied"
        match = got == expected
        ok &= match
        print(f"| {n} | {name} | {expected} | {status} | {'✅' if match else '❌'} {got} |")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
