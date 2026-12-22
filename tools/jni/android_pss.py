"""Sample only the private Android inference process; no model data collected."""
import argparse
import re
import subprocess
import time

def parse_pss(report):
    match = re.search(r"TOTAL PSS:\s*([\d,]+)", report)
    if not match:
        match = re.search(r"^\s*TOTAL\s+([\d,]+)\s", report, re.M)
    if not match:
        raise ValueError("No TOTAL PSS; check device, permissions and process")
    return int(match.group(1).replace(",", ""))

def shell(*args):
    return subprocess.check_output(["adb", "shell", *args], text=True, timeout=10).strip()

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--seconds", type=int, default=60)
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        assert parse_pss("TOTAL PSS: 12,300 TOTAL RSS: 14500") == 12300
        assert parse_pss("  TOTAL  8123  123") == 8123
        try:
            parse_pss("TOTAL RSS: 55")
        except ValueError:
            pass
        else:
            raise AssertionError("RSS is not PSS")
        raise SystemExit(0)
    if not 1 <= args.seconds <= 3600:
        parser.error("seconds must be 1..3600")
    name = "dev.ascii.engine:inference"
    pid = shell("pidof", name)
    if not pid.isdecimal():
        raise SystemExit("Expected one live inference service")
    start = time.monotonic()
    peak = 0
    print("seconds,pss_kib")
    while time.monotonic() - start < args.seconds:
        value = parse_pss(shell("dumpsys", "meminfo", pid))
        if shell("pidof", name) != pid:
            raise SystemExit("Process changed; measurement invalid")
        peak = max(peak, value)
        print(f"{time.monotonic()-start:.3f},{value}", flush=True)
        time.sleep(0.5)
    print(f"# sampled_peak_kib={peak}")
