#!/usr/bin/env python3
"""Simple load generator through the Ingress, to watch the Grafana dashboard and the HPA react.

  python3 scripts/load-test.py                                   # http://dev.hospital.local, 3 minutes
  python3 scripts/load-test.py --seconds 300 --threads-per-user 3
  python3 scripts/load-test.py --base http://127.0.0.1 --host dev.hospital.local

Logs in as the 8 demo users (dev seed) and keeps calling read endpoints; appointment availability is the
heaviest one (database + a call to doctor-service), so appointment-service's CPU rises and its
HorizontalPodAutoscaler adds pods. The gateway rate-limits each user (10 req/s, burst 20), so more threads per
user also produce some 429s, which the dashboard shows as 4xx. Standard library only; prints one line per 10 s.
"""
import argparse
import collections
import datetime
import json
import threading
import time
import urllib.error
import urllib.request

USERS = [("priya", "Patient@123"), ("rahul", "Patient@123"), ("admin", "Admin@123"),
         ("dr.mehta", "Doctor@123"), ("dr.iyer", "Doctor@123"), ("dr.kumar", "Doctor@123"),
         ("dr.rao", "Doctor@123"), ("dr.nair", "Doctor@123")]


def request(args, method, path, token=None, body=None):
    headers = {"Content-Type": "application/json"}
    if args.host:
        headers["Host"] = args.host
    if token:
        headers["Authorization"] = "Bearer " + token
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(args.base + path, method=method, headers=headers, data=data)
    try:
        with urllib.request.urlopen(req, timeout=15) as response:
            return response.status, response.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()
    except OSError:
        return 0, b""                  # connection error / timeout


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--base", default="http://dev.hospital.local")
    parser.add_argument("--host", default=None, help="Host header, when --base is an IP")
    parser.add_argument("--seconds", type=int, default=180)
    parser.add_argument("--threads-per-user", type=int, default=2)
    args = parser.parse_args()

    tokens = []
    for username, password in USERS:
        status, body = request(args, "POST", "/api/auth/login", body={"username": username, "password": password})
        if status != 200:
            raise SystemExit(f"login {username} failed: {status} {body[:200]!r}")
        tokens.append(json.loads(body)["accessToken"])

    today = datetime.date.today()
    paths = [f"/api/appointments/availability?doctorId={d}&date={today + datetime.timedelta(days=n)}"
             for d in range(1, 6) for n in range(1, 8)] + ["/api/doctors?page=0&size=10", "/api/departments"]
    counts = collections.Counter()
    lock = threading.Lock()
    stop = time.time() + args.seconds

    def worker(token, offset):
        i = offset
        while time.time() < stop:
            status, _ = request(args, "GET", paths[i % len(paths)], token)
            i += 1
            with lock:
                counts[status] += 1

    threads = [threading.Thread(target=worker, args=(t, n * 7), daemon=True)
               for t in tokens for n in range(args.threads_per_user)]
    for t in threads:
        t.start()
    print(f"{len(threads)} threads, {len(tokens)} users, {args.seconds} s against {args.base}")
    last_total, start = 0, time.time()
    while any(t.is_alive() for t in threads):
        time.sleep(10)
        with lock:
            snapshot = dict(counts)
        total = sum(snapshot.values())
        print(f"{int(time.time() - start):4d}s  {(total - last_total) / 10:6.1f} req/s  status counts so far: "
              + ", ".join(f"{k}={v}" for k, v in sorted(snapshot.items())))
        last_total = total
    print("done:", dict(sorted(counts.items())))


if __name__ == "__main__":
    main()
