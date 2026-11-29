#!/usr/bin/env python3
"""End-to-end checks through the gateway, against Docker Compose or Kubernetes (standard library only).

  python3 scripts/e2e-check.py                     # Compose: http://localhost:8080
  BASE=http://127.0.0.1:8088 HOST_HEADER=dev.hospital.local python3 scripts/e2e-check.py
  python3 scripts/e2e-check.py flow|race|idem|ratelimit

Needs the demo seed (dev / Compose), because it logs in as the README users. Exit code 1 if a check fails.
  flow       book, replay with the same Idempotency-Key, 409 taken slot, 422 non-slot time, confirm,
             reschedule, cancel, rebook the cancelled slot, 401 without a token
  race       10 new patients book the same slot in parallel, 3 rounds: expect 1 x 201 + 9 x 409
  idem       6 parallel requests with one Idempotency-Key: expect 6 x 201 and a single appointment
  ratelimit  40 parallel requests from one user: expect some 429 from the gateway
"""
import concurrent.futures as cf
import datetime
import json
import os
import sys
import time
import urllib.error
import urllib.request
import uuid

BASE = os.environ.get("BASE", "http://localhost:8080")
HOST_HEADER = os.environ.get("HOST_HEADER")   # e.g. dev.hospital.local when /etc/hosts is not set up
results = []


def call(method, path, token=None, body=None, headers=None):
    h = {"Content-Type": "application/json"}
    if HOST_HEADER:
        h["Host"] = HOST_HEADER
    if token:
        h["Authorization"] = "Bearer " + token
    h.update(headers or {})
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, method=method, headers=h, data=data)
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            raw = r.read()
            return r.status, (json.loads(raw) if raw else None), dict(r.headers)
    except urllib.error.HTTPError as e:
        raw = e.read()
        try:
            return e.code, json.loads(raw), dict(e.headers)
        except ValueError:
            return e.code, raw.decode(errors="replace"), dict(e.headers)


def check(name, ok, detail=""):
    results.append((name, bool(ok)))
    print(("PASS " if ok else "FAIL ") + name + (f"  [{detail}]" if detail != "" else ""))


def login(username, password):
    status, body, _ = call("POST", "/api/auth/login", body={"username": username, "password": password})
    if status != 200:
        raise SystemExit(f"login {username} failed: {status} {body}")
    return body["accessToken"]


def weekday_from(days_ahead):
    d = datetime.date.today() + datetime.timedelta(days=days_ahead)
    while d.weekday() >= 5:          # Mon-Fri (Dr Mehta and Dr Rao work weekdays)
        d += datetime.timedelta(days=1)
    return d


def free_slots(token, doctor_id, date):
    status, body, _ = call("GET", f"/api/appointments/availability?doctorId={doctor_id}&date={date}", token)
    if status != 200:
        raise SystemExit(f"availability failed: {status} {body}")
    return [s["start"] for s in body["available"]]


def flow():
    priya, mehta = login("priya", "Patient@123"), login("dr.mehta", "Doctor@123")
    status, me, _ = call("GET", "/api/patients/me", priya)
    check("patients/me", status == 200, me.get("firstName") if status == 200 else me)

    for ahead in range(3, 30):          # first weekday without leave that has two free slots
        date = weekday_from(ahead)
        slots = free_slots(priya, 1, date)
        if len(slots) >= 2:
            break
    first, second = slots[0], slots[1]
    key = str(uuid.uuid4())
    s1, a1, _ = call("POST", "/api/appointments", priya, {"doctorId": 1, "slotStart": first, "reason": "Chest pain"},
                     {"Idempotency-Key": key})
    check("book -> 201", s1 == 201, s1)
    s2, a2, _ = call("POST", "/api/appointments", priya, {"doctorId": 1, "slotStart": first, "reason": "Chest pain"},
                     {"Idempotency-Key": key})
    check("replay same Idempotency-Key -> same appointment", s2 in (200, 201) and a2.get("id") == a1.get("id"), s2)
    s3, b3, _ = call("POST", "/api/appointments", login("rahul", "Patient@123"), {"doctorId": 1, "slotStart": first})
    check("taken slot -> 409", s3 == 409, b3.get("code") if isinstance(b3, dict) else b3)
    s4, b4, _ = call("POST", "/api/appointments", priya, {"doctorId": 1, "slotStart": first[:11] + "09:07"})
    check("non-slot time -> 422", s4 == 422, b4.get("code") if isinstance(b4, dict) else b4)
    check("booked slot no longer offered", first not in free_slots(priya, 1, date))
    aid = a1["id"]
    status, body, _ = call("PATCH", f"/api/appointments/{aid}/status", mehta, {"status": "CONFIRMED"})
    check("doctor confirms -> CONFIRMED", status == 200 and body.get("status") == "CONFIRMED", status)
    status, body, _ = call("POST", f"/api/appointments/{aid}/reschedule", priya, {"newSlotStart": second})
    check("reschedule -> 200", status == 200, status)
    check("old slot offered again", first in free_slots(priya, 1, date))
    status, body, _ = call("POST", f"/api/appointments/{body.get('id', aid)}/cancel", priya, {"reason": "Feeling better"})
    check("cancel -> CANCELLED", status == 200 and body.get("status") == "CANCELLED", status)
    status, _, _ = call("POST", "/api/appointments", priya, {"doctorId": 1, "slotStart": second})
    check("rebook cancelled slot -> 201", status == 201, status)
    status, _, _ = call("GET", f"/api/appointments?from={date}&to={date}", mehta)
    check("doctor lists own appointments", status == 200, status)
    status, body, _ = call("GET", "/api/appointments")
    check("no token -> 401 ProblemDetail", status == 401 and isinstance(body, dict) and "type" in body, status)


def new_patients(count):
    tokens, stamp = [], int(time.time())
    for i in range(count):
        user = f"e2e{stamp}{i}"
        status, body, _ = call("POST", "/api/auth/register",
                               body={"username": user, "email": f"{user}@example.com", "password": "Patient@123"})
        if status != 201:
            raise SystemExit(f"register failed: {status} {body}")
        token = login(user, "Patient@123")
        status, body, _ = call("POST", "/api/patients/me", token, {
            "firstName": "Test", "lastName": f"Patient{i}", "dateOfBirth": "1990-01-01", "gender": "MALE",
            "phone": f"98765432{i:02d}", "email": f"{user}@example.com"})
        if status != 201:
            raise SystemExit(f"create profile failed: {status} {body}")
        tokens.append(token)
        time.sleep(0.15)                 # stay under the anonymous rate limit while setting up
    return tokens


def race(tokens):
    priya = login("priya", "Patient@123")
    for rnd in range(3):
        slot = None
        for ahead in range(0, 20):       # Dr Rao (id 4): the last free slot of some weekday
            slots = free_slots(priya, 4, weekday_from(8 + 7 * rnd + ahead))
            if slots:
                slot = slots[-1]
                break
        time.sleep(2.5)                  # refill the rate-limit buckets
        with cf.ThreadPoolExecutor(len(tokens)) as pool:
            codes = list(pool.map(lambda t: call("POST", "/api/appointments", t, {"doctorId": 4, "slotStart": slot})[0],
                                  tokens))
        check(f"race {rnd + 1}: {len(tokens)} parallel on {slot} -> 1 x 201 + rest 409",
              codes.count(201) == 1 and codes.count(409) == len(tokens) - 1, sorted(codes))


def idem(token):
    slot = free_slots(login("priya", "Patient@123"), 1, weekday_from(5))[-1]
    key = str(uuid.uuid4())
    time.sleep(2.5)
    with cf.ThreadPoolExecutor(6) as pool:
        res = list(pool.map(lambda _: call("POST", "/api/appointments", token, {"doctorId": 1, "slotStart": slot},
                                           {"Idempotency-Key": key}), range(6)))
    codes = [r[0] for r in res]
    ids = {r[1].get("id") for r in res if isinstance(r[1], dict)}
    check("6 parallel with one Idempotency-Key -> 6 x 201, one appointment",
          codes.count(201) == 6 and len(ids) == 1, f"{codes} ids={ids}")


def ratelimit():
    token = login("rahul", "Patient@123")
    time.sleep(3)
    with cf.ThreadPoolExecutor(40) as pool:
        codes = list(pool.map(lambda _: call("GET", "/api/departments", token)[0], range(40)))
    check("40 parallel -> some 429 from the gateway", codes.count(429) > 0 and codes.count(200) >= 20,
          f"200={codes.count(200)} 429={codes.count(429)}")


if __name__ == "__main__":
    what = sys.argv[1] if len(sys.argv) > 1 else "all"
    if what in ("all", "flow"):
        flow()
    if what in ("all", "race"):
        race(new_patients(10))
    if what in ("all", "idem"):
        idem(new_patients(1)[0])
    if what in ("all", "ratelimit"):
        ratelimit()
    failed = [name for name, ok in results if not ok]
    print(f"\n{len(results) - len(failed)}/{len(results)} passed")
    sys.exit(1 if failed else 0)
