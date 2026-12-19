"""Fast checks with synthetic results. No Docker, JDK, k6 or network required."""
import contextlib
import io
import json
import subprocess
import tempfile
import unittest
from pathlib import Path

import summarize


ROOT = Path(__file__).resolve().parents[1]


def sample():
    return {"metrics": {
        "http_reqs{scenario:list}": {"values": {"count": 20}},
        "http_req_failed{scenario:list}": {"values": {"rate": 0}},
        "list_incomplete": {"values": {"rate": 0}},
        "list_ok": {"values": {"count": 20}},
        summarize.LATENCY: {"values": {"p(50)": 1, "p(95)": 2, "p(99)": 3, "max": 4}},
    }}


class ResultsTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.out = Path(tmp.name)
        self.plan = self.out / "environment.txt"
        self.plan.write_text("queries: genre | rates: 10 | repetitions: 1 | duration: 2s\n"
                             "cache modes: none | WORK_LIST_CACHE_TTL: 60s\n")
        self.path = self.out / "list_genre_r10_none_1.json"
        self.path.write_text(json.dumps(sample()))
        self.path.with_suffix(".resources").write_text("k6_end=5\n")
        self.path.with_suffix(".cpu").write_text("3 1 2 3\n5 2 4 6\n")

    def test_dropped_iterations_differ_from_http_failures(self):
        data = sample()
        data["metrics"]["dropped_iterations"] = {"values": {"count": 5}}
        self.path.write_text(json.dumps(data))
        row = summarize.row(self.path, 2)
        self.assertIn("| 10 | 10 | 10 | 0.00 |", row)
        self.assertIn("| - | 5 | 0.00 |", row)

    def test_missing_latency_and_invalid_data_do_not_become_zero(self):
        data = sample()
        del data["metrics"][summarize.LATENCY]["values"]["p(95)"]
        for bad in (data, {"metrics": {}}, {**sample(), "setup_data": {}}):
            self.path.write_text(json.dumps(bad))
            with self.assertRaises((KeyError, ValueError)):
                summarize.read_metrics(self.path)

    def test_missing_run_produces_no_partial_table(self):
        self.plan.write_text(self.plan.read_text().replace("repetitions: 1", "repetitions: 2"))
        with contextlib.redirect_stdout(io.StringIO()) as output:
            with self.assertRaisesRegex(ValueError, "missing"):
                summarize.summarize(self.out)
        self.assertEqual("", output.getvalue())

    def test_double_digit_repetitions_exclude_warmup(self):
        self.plan.write_text(self.plan.read_text().replace("repetitions: 1", "repetitions: 10"))
        self.path.with_suffix(".warmup.json").touch()
        for n in range(2, 11):
            (self.out / f"list_genre_r10_none_{n}.json").touch()
        duration, names = summarize.planned_runs(self.out)
        self.assertEqual(2, duration)
        self.assertEqual(10, len(names))
        self.assertIn("list_genre_r10_none_10", names)

    def test_no_default_duration_or_fabricated_cpu(self):
        self.plan.write_text(self.plan.read_text().replace("2s", "broken"))
        with self.assertRaises(ValueError):
            summarize.planned_runs(self.out)
        self.path.with_suffix(".cpu").write_text("3 1 2 3\n")
        with self.assertRaises(ValueError):
            summarize.row(self.path, 2)


class RunnerTest(unittest.TestCase):
    def test_warmup_has_one_rate_and_failure_stops_before_measurement(self):
        with tempfile.TemporaryDirectory() as temp:
            fake = Path(temp) / "k6"
            fake.write_text("""#!/bin/bash
for arg in "$@"; do
  case $arg in RATE=*|DURATION=*|QUERY=*) echo "$arg" ;; esac
done
exit 42
""")
            fake.chmod(0o700)
            script = """
source loadtest/run_list_baseline.sh
OUT=$1
PATH="$OUT:$PATH"
WARMUP_RATE=3
WARMUP=2s
DURATION=30s
docker() { exit 99; }
measure "$OUT/sample" none genre 2000
"""
            result = subprocess.run(["bash", "-c", script, "test", temp], cwd=ROOT,
                                    capture_output=True, text=True)
            self.assertEqual(42, result.returncode, result.stderr)
            args = (Path(temp) / "sample.warmup.log").read_text().splitlines()
            self.assertCountEqual(["RATE=3", "DURATION=2s", "QUERY=genre"], args)
            self.assertFalse((Path(temp) / "sample.log").exists())


    def test_start_failure_removes_only_created_id(self):
        script = """
set -eu
docker() {
  case $1 in
    create) echo owned-id ;;
    start) return 39 ;;
    rm) echo "$*" >&2 ;;
    *) exit 100 ;;
  esac
}
source loadtest/lib/containers.sh
trap remove_containers EXIT
start_database
"""
        result = subprocess.run(["bash", "-c", script], cwd=ROOT, capture_output=True, text=True)
        self.assertEqual(39, result.returncode)
        self.assertEqual("rm -fv owned-id", result.stderr.strip())


if __name__ == "__main__":
    unittest.main()
