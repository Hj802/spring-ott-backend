#!/usr/bin/env python3
"""Validate k6 output and aggregate the list scenario (excluding setup logins)."""
import argparse
import json
import math
import re
from pathlib import Path

LATENCY = "http_req_duration{scenario:list,expected_response:true}"


def seconds(text):
    if not re.fullmatch(r"[1-9][0-9]*s", text):
        raise ValueError(f"invalid duration: {text}")
    return int(text[:-1])


def read_metrics(path):
    data = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(data, dict) or "setup_data" in data:
        raise ValueError(f"{path.name}: unexpected k6 summary or setup data")
    m = data["metrics"]

    def value(name, key):
        number = m[name]["values"][key]
        if type(number) not in (int, float) or not math.isfinite(number) or number < 0:
            raise ValueError(f"{path.name}: invalid {name}.{key}")
        return number

    sent = value("http_reqs{scenario:list}", "count")
    ok = value("list_ok", "count")
    errors = value("http_req_failed{scenario:list}", "rate")
    incomplete = value("list_incomplete", "rate")
    if not 0 < ok <= sent or errors > 1 or incomplete > 1:
        raise ValueError(f"{path.name}: no successful sample or inconsistent counters")
    # k6 omits these metrics when there are no drops or failed HTTP requests.
    dropped = value("dropped_iterations", "count") if "dropped_iterations" in m else 0
    error_ms = value("error_duration", "p(95)") if errors else None
    return {
        "sent": sent, "ok": ok, "errors": errors, "dropped": dropped,
        "incomplete": incomplete, "error_ms": error_ms,
        **{k: value(LATENCY, k) for k in ("p(50)", "p(95)", "p(99)", "max")},
    }


def planned_runs(out):
    """Reconstruct the run matrix, including pre-cache (003) filenames."""
    env = (out / "environment.txt").read_text(encoding="utf-8")
    plan = re.search(r"^queries: (.+?) \| rates: (.+?) \| repetitions: ([1-9]\d*) \| duration: (\S+)$",
                     env, re.MULTILINE)
    if not plan:
        raise ValueError("missing or invalid measurement plan in environment.txt")
    queries, rates, reps, duration = plan.groups()
    modes = re.search(r"^cache modes: (.+?) \|", env, re.MULTILINE)
    suffixes = ["_" + c for c in modes[1].split()] if modes else [""]
    expected = {f"list_{q}_r{rate}{suffix}_{rep}"
                for q in queries.split() for rate in rates.split()
                for suffix in suffixes for rep in range(1, int(reps) + 1)}
    found = {p.stem for p in out.glob("list_*.json") if not p.name.endswith(".warmup.json")}
    if not expected or expected != found:
        raise ValueError(f"run matrix mismatch: missing {sorted(expected-found)}, extra {sorted(found-expected)}")
    return seconds(duration), sorted(found)


def hit_ratio(resources, name):
    if "_redis_" not in name:
        return "-"
    hits, misses = int(resources["redis_hits"]), int(resources["redis_misses"])
    if min(hits, misses) < 0:
        raise ValueError(f"{name}: Redis counters went backwards")
    return f"{100 * hits / (hits + misses):.2f}" if hits + misses else "0"


def scenario_cores(cpu_file, k6_end, duration):
    samples = [tuple(map(float, line.split())) for line in cpu_file.read_text().splitlines()]
    window = [s for s in samples if s and k6_end - duration - 1 <= s[0] <= k6_end]
    if len(window) < 2 or any(len(s) not in (3, 4) for s in window):
        raise ValueError(f"{cpu_file.name}: missing CPU samples")
    first, last = window[0], window[-1]
    elapsed = last[0] - first[0]
    if elapsed <= 0 or any(not math.isfinite(s[i]) for s in window for i in (1, 2)):
        raise ValueError(f"{cpu_file.name}: invalid CPU samples")
    k6 = "-"
    if len(first) == len(last) == 4 and math.isfinite(first[3]) and math.isfinite(last[3]):
        k6 = f"{(last[3] - first[3]) / elapsed:.2f}"
    return (last[1] - first[1]) / elapsed, (last[2] - first[2]) / elapsed, k6


def row(path, duration):
    name = path.stem
    m = read_metrics(path)
    target = int(re.search(r"_r(\d+)_", name).group(1))
    resources = dict(line.split("=", 1) for line in path.with_suffix(".resources").read_text().split())
    app, db, k6 = scenario_cores(path.with_suffix(".cpu"), float(resources["k6_end"]), duration)
    error_p95 = "-" if m["error_ms"] is None else f"{m['error_ms']:.1f}"
    return (
        f"| {name} | {target} | {m['sent'] / duration:.0f} | {m['ok'] / duration:.0f}"
        f" | {100 * m['errors']:.2f} | {m['p(50)']:.2f} | {m['p(95)']:.2f}"
        f" | {m['p(99)']:.2f} | {m['max']:.1f} | {error_p95} | {m['dropped']}"
        f" | {100 * m['incomplete']:.2f} | {app:.2f} | {db:.2f} | {k6}"
        f" | {hit_ratio(resources, name)} |"
    )


def summarize(out):
    duration, names = planned_runs(out)
    rows = [row(out / f"{name}.json", duration) for name in names]
    print(f"Scenario duration used for rates: {duration}s\n")
    print("| run | target/s | sent/s | success/s | error % | success p50 | p95 | p99 | max"
          " | error p95 | dropped | incomplete % | app CPU | MySQL CPU | k6 CPU | Redis hit % |")
    print("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|")
    print("\n".join(rows))
    print("\nLatency in ms. Redis hit % = keyspace hits / (hits + misses) during the measured"
          " run. CPU = average cores used during the last scenario-length window before k6"
          " ended (k6 setup logins excluded).")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("path", type=Path)
    options = parser.add_mutually_exclusive_group()
    options.add_argument("--warmup", nargs=2, metavar=("RATE", "DURATION"))
    options.add_argument("--check", metavar="DURATION")
    args = parser.parse_args()
    try:
        if args.warmup:
            rate, duration = args.warmup
            m = read_metrics(args.path)
            t = seconds(duration)
            print(f"{args.path.name} target={rate}/s duration={duration} sent={m['sent']/t:.2f}/s"
                  f" success={m['ok']/t:.2f}/s dropped={m['dropped']}")
            if m["errors"] or m["incomplete"]:
                raise ValueError("warm-up returned failed or incomplete responses")
        elif args.check:
            row(args.path, seconds(args.check))
        else:
            summarize(args.path)
    except (OSError, ValueError, KeyError, TypeError) as exc:
        parser.exit(1, f"{args.path}: invalid benchmark result ({exc})\n")


if __name__ == "__main__":
    main()
