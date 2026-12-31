#!/usr/bin/env python3
"""Exercise the entire virtual deal through REST on a local Compose instance."""

import argparse
from concurrent.futures import ThreadPoolExecutor
from decimal import Decimal
from http.client import HTTPConnection
import json
import math
import os
from time import perf_counter
from uuid import uuid4

ORDERS = "/api/v1/orders"
WALLET = "/api/v1/wallet"
PRICE = 10
ACTIONS = (("PUBLISH", "customer"), ("CAPTURE", "executor"), ("START", "executor"),
           ("DELIVER", "executor"), ("APPROVE", "customer"))


def request(connection, token, method, path, status, payload=None, key=None):
    headers = {"Authorization": f"Bearer {token}"}
    if payload is not None:
        headers["Content-Type"] = "application/json"
    if key is not None:
        headers["Idempotency-Key"] = str(key)
    start = perf_counter()
    connection.request(method, path, json.dumps(payload) if payload is not None else None, headers)
    response = connection.getresponse()
    content = response.read()
    elapsed_ms = (perf_counter() - start) * 1000
    if response.status != status:
        raise RuntimeError(f"{method} {path}: expected HTTP {status}, got {response.status}")
    return json.loads(content, parse_float=Decimal), elapsed_ms


def deal(connection, tokens):
    start = perf_counter()
    order, elapsed = request(connection, tokens["customer"], "POST", ORDERS, 201,
                             {"title": "Synthetic benchmark order", "description": "Reproducible virtual deal",
                              "price": PRICE}, uuid4())
    samples = [elapsed]
    for action, actor in ACTIONS:
        order, elapsed = request(connection, tokens[actor], "POST",
                                 f"{ORDERS}/{order['id']}/actions/{action}", 200)
        samples.append(elapsed)
    if order["status"] != "COMPLETED":
        raise RuntimeError("Order did not reach COMPLETED")
    return samples, (perf_counter() - start) * 1000


def run_batch(port, tokens, threads, count):
    def worker(worker_count):
        connection = HTTPConnection("127.0.0.1", port, timeout=15)
        try:
            return [deal(connection, tokens) for _ in range(worker_count)]
        finally:
            connection.close()

    start = perf_counter()
    with ThreadPoolExecutor(max_workers=threads) as pool:
        groups = pool.map(worker, (count // threads + (i < count % threads) for i in range(threads)))
        results = [sample for group in groups for sample in group]
    return results, perf_counter() - start


def percentiles(values):
    ordered = sorted(values)
    return {f"p{int(p * 100)}": round(ordered[math.ceil(p * len(ordered)) - 1], 2)
            for p in (0.50, 0.95, 0.99)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--threads", type=int, default=8)
    parser.add_argument("--deals", type=int, default=200)
    parser.add_argument("--warmup", type=int, default=20)
    parser.add_argument("--port", type=int, default=8080)
    args = parser.parse_args()
    if args.threads < 1 or args.deals < 1 or args.warmup < 0:
        parser.error("threads and deals must be positive, warmup must be nonnegative")
    tokens = {name: os.environ[f"JOBBOT_API_{name.upper()}_TOKEN"]
              for name in ("customer", "executor", "operator")}
    customer_id = int(os.environ.get("JOBBOT_API_CUSTOMER_ID", "10001"))
    count = args.deals + args.warmup

    connection = HTTPConnection("127.0.0.1", args.port, timeout=15)
    try:
        customer_before, _ = request(connection, tokens["customer"], "GET", WALLET, 200)
        executor_before, _ = request(connection, tokens["executor"], "GET", WALLET, 200)
        request(connection, tokens["operator"], "POST", f"/api/v1/ops/wallets/{customer_id}/top-ups", 200,
                {"amount": count * PRICE, "description": "Synthetic benchmark funding"}, uuid4())
        if args.warmup:
            run_batch(args.port, tokens, args.threads, args.warmup)
        results, duration = run_batch(args.port, tokens, args.threads, args.deals)
        customer_after, _ = request(connection, tokens["customer"], "GET", WALLET, 200)
        executor_after, _ = request(connection, tokens["executor"], "GET", WALLET, 200)
    finally:
        connection.close()
    if customer_after != customer_before or executor_after["available"] - executor_before["available"] != count * PRICE:
        raise RuntimeError("Balance reconciliation failed")
    samples = [latency for requests, _ in results for latency in requests]
    print(json.dumps({"threads": args.threads, "warmup_deals": args.warmup, "measured_deals": len(results),
                      "measured_requests": len(samples), "seconds": round(duration, 3),
                      "requests_per_second": round(len(samples) / duration, 2),
                      "http_ms": percentiles(samples), "deal_ms": percentiles([ms for _, ms in results]),
                      "balance_reconciliation": "ok"}, indent=2))


if __name__ == "__main__":
    main()
