#!/usr/bin/env python3
"""Regenerate the README screenshots from synthetic data.

  backend/.venv/bin/python scripts/readme-screenshots.py              review in tmp/preview/
  backend/.venv/bin/python scripts/readme-screenshots.py --apply      also update docs/assets/

Everything runs against a throwaway PostgreSQL + PostGIS cluster created in a temporary directory
(binaries from PG_BIN, default Homebrew postgresql@18) and removed afterwards. The backend is
started with Settings(_env_file=None), so .env and the development database are never read. A
synthetic owner (example.com) imports synthetic TCX runs through the real import API; the routes in
readme-screenshots/routes.json follow public OpenStreetMap paths and are not recorded tracks. The
production frontend build is served locally and captured with Playwright in Chrome. The basemap
loads live OpenFreeMap tiles; no other request leaves the machine.
"""

import argparse
import importlib.util
import json
import math
import os
import random
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import time
from datetime import UTC, date, datetime, timedelta
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
HERE = REPO / "scripts" / "readme-screenshots"
BACKEND = REPO / "backend"
FRONTEND = REPO / "frontend"
VENV = BACKEND / ".venv" / "bin"
ASSETS = REPO / "docs" / "assets"
DEFAULT_OUT = REPO / "tmp" / "preview" / "readme-screenshots"
DB = "readme_shots_test"
OWNER = {"email": "owner@example.com", "username": "runner", "password": "Synthetic-readme-2026"}
DETAIL_ROUTE = "衡复街区慢跑"
SH = timedelta(hours=8)

# Capture name -> (docs/assets name, size). Sizes match the README layout; None keeps 2x captures.
ASSET_MAP = {
    **{
        f"{p}-{t}.png": (f"{p}-{t}.png", None)
        for p in ("dashboard", "activities", "activity", "footprints")
        for t in ("light", "dark")
    },
    "dashboard-phone-light.png": ("phone-dashboard.png", None),
    "activity-phone-light.png": ("phone-activity.png", None),
    "poster-sport.png": ("poster-sport.png", (688, 1222)),
    "poster-ticket.png": ("poster-ticket.png", (688, 1222)),
    "wall-classic.png": ("wall-classic.png", (820, 1458)),
    "wall-gallery.png": ("wall-gallery.png", (820, 1458)),
    "hero.png": ("hero.png", None),
}

# (route, kind, base pace in s/km). Interval/recovery/long runs get generic titles.
KINDS = [
    ("滨江晨跑", "easy", 330),
    ("苏州河步道", "easy", 335),
    ("衡复街区慢跑", "easy", 340),
    ("人民广场环线", "easy", 338),
    ("陆家嘴滨江", "easy", 332),
    ("中山公园晨跑", "easy", 342),
    ("世纪公园两圈", "easy", 336),
    ("世纪公园湖边跑", "recovery", 370),
    ("龙腾大道节奏跑", "tempo", 290),
    ("龙腾大道节奏跑", "interval", 300),
]
LONG = ("滨江长距离", "long", 345)
TITLE = {"interval": "间歇训练", "recovery": "恢复跑", "long": "周末长距离"}


def load_verify():
    spec = importlib.util.spec_from_file_location("verify", REPO / "scripts" / "verify.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def wait_for(url: str, process: subprocess.Popen, log: Path, timeout: float = 90) -> None:
    import httpx

    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise SystemExit(f"process exited early; see {log}")
        try:
            if httpx.get(url, timeout=2).status_code < 500:
                return
        except httpx.HTTPError:
            pass
        time.sleep(0.5)
    raise SystemExit(f"timed out waiting for {url}; see {log}")


def hav(a, b) -> float:
    la1, lo1, la2, lo2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = (
        math.sin((la2 - la1) / 2) ** 2
        + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2
    )
    return 2 * 6371000 * math.asin(math.sqrt(h))


def tcx(points, start: datetime, base_pace: float, kind: str, rng: random.Random) -> bytes:
    """One TCX run: a point every 2 s along the route, a lap per km with HR, calories and steps.

    A fixed 2 s step keeps implied speeds smooth; per-point distance steps with whole-second
    timestamps would trip the importer's SPEED_JUMP check.
    """
    pts = [points[0]]
    for a, b in zip(points, points[1:], strict=False):
        n = max(1, int(hav(a, b) // 2))
        pts += [
            (a[0] + (b[0] - a[0]) * i / n, a[1] + (b[1] - a[1]) * i / n) for i in range(1, n + 1)
        ]
    cum = [0.0]
    for a, b in zip(pts, pts[1:], strict=False):
        cum.append(cum[-1] + hav(a, b))
    length, total, j, t, i = cum[-1], 0.0, 0, start, 0
    laps, lap, lap_km, noise = [], [], 0, (0.0, 0.0)
    while True:
        km = int(total // 1000)
        if km != lap_km:
            laps.append(lap)
            lap, lap_km = [], km
        while j < len(cum) - 2 and cum[j + 1] < total:
            j += 1
        f = min(max((total - cum[j]) / max(cum[j + 1] - cum[j], 1e-9), 0), 1)
        a, b = pts[j], pts[j + 1]
        # Slowly drifting GPS error rather than independent per-point jitter.
        noise = (noise[0] * 0.9 + rng.gauss(0, 0.4), noise[1] * 0.9 + rng.gauss(0, 0.4))
        lat = a[0] + (b[0] - a[0]) * f + noise[0] / 111000
        lon = a[1] + (b[1] - a[1]) * f + noise[1] / 95000
        lap.append((lat, lon, t, 4.0 + 2.5 * math.sin(i / 60) + rng.gauss(0, 0.2), total))
        if total >= length:
            break
        pace = base_pace * (1 + 0.04 * math.sin(total / 700))
        if kind == "interval":
            pace *= 0.86 if km % 2 == 0 else 1.12
        total = min(length, total + 2 * 1000 / pace)
        t += timedelta(seconds=2)
        i += 1
    laps.append(lap)

    def stamp(value: datetime) -> str:
        return value.strftime("%Y-%m-%dT%H:%M:%SZ")

    hr_base = 168 - (base_pace - 270) / 6 + (6 if kind == "interval" else 0)
    xml = [
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2">',
        f'<Activities><Activity Sport="Running"><Id>{stamp(start)}</Id>',
    ]
    for lap in (lap for lap in laps if len(lap) > 1):
        seconds = (lap[-1][2] - lap[0][2]).total_seconds()
        meters = lap[-1][4] - lap[0][4]
        xml += [
            f'<Lap StartTime="{stamp(lap[0][2])}">',
            f"<TotalTimeSeconds>{seconds:.1f}</TotalTimeSeconds>",
            f"<DistanceMeters>{meters:.1f}</DistanceMeters>",
            f"<Calories>{int(meters * 0.068)}</Calories>",
            f"<AverageHeartRateBpm><Value>{int(hr_base + rng.gauss(0, 3))}</Value>",
            f"</AverageHeartRateBpm><Steps>{int(seconds * 2.9)}</Steps>",
            "<Intensity>Active</Intensity><TriggerMethod>Distance</TriggerMethod><Track>",
        ]
        xml += [
            f"<Trackpoint><Time>{stamp(when)}</Time><Position><LatitudeDegrees>{lat:.7f}"
            f"</LatitudeDegrees><LongitudeDegrees>{lon:.7f}</LongitudeDegrees></Position>"
            f"<AltitudeMeters>{ele:.1f}</AltitudeMeters></Trackpoint>"
            for lat, lon, when, ele, _ in lap
        ]
        xml.append("</Track></Lap>")
    xml.append("</Activity></Activities></TrainingCenterDatabase>")
    return "\n".join(xml).encode()


def seed(api: str, origin: str) -> str:
    """Import ~21 months of runs ending yesterday; return the detail-page activity id."""
    import httpx

    routes = json.loads((HERE / "routes.json").read_text())["routes"]
    rng = random.Random(20261208)
    end = date.today() - timedelta(days=1)
    first = end - timedelta(days=645)
    with httpx.Client(base_url=api, timeout=120) as client:
        token = client.get("/api/v1/auth/csrf").json()["data"]["csrf_token"]
        login = {"email": OWNER["email"], "password": OWNER["password"]}
        client.post(
            "/api/v1/auth/login", json=login, headers={"Origin": origin, "X-CSRF-Token": token}
        ).raise_for_status()
        token = client.get("/api/v1/auth/csrf").json()["data"]["csrf_token"]
        headers = {"Origin": origin, "X-CSRF-Token": token}
        client.patch("/api/v1/me", json={"display_name": "晨跑者"}, headers=headers)
        for period, km in (("year", 1000), ("month", 100), ("week", 25)):
            client.put(
                f"/api/v1/me/running-goals/{period}", json={"target_km": km}, headers=headers
            )
        day, last, count = first, None, 0
        while day <= end:
            chance = (
                0.33 if day.month in (7, 8) else 0.52 if day.month in (3, 4, 5, 10, 11, 12) else 0.4
            )
            if rng.random() < chance:
                weekend = day.weekday() >= 5
                if weekend and rng.random() < 0.6:
                    route, kind, pace = LONG
                else:
                    route, kind, pace = rng.choice([k for k in KINDS if k[0] != last])
                last = route
                # Fitness improves slowly over the period.
                pace = pace - 18 * (day - first).days / 645 + rng.gauss(0, 6)
                hour = rng.choice([7, 8]) if weekend else rng.choice([6, 6, 7, 7, 19, 20])
                start = datetime(day.year, day.month, day.day, hour, rng.randint(0, 50), tzinfo=UTC)
                body = tcx(routes[route], start - SH, pace, kind, rng)
                response = client.post(
                    "/api/v1/tcx-imports",
                    headers=headers,
                    data={"title": TITLE.get(kind, route), "timezone": "Asia/Shanghai"},
                    files={
                        "file": (f"run-{count:03d}.tcx", body, "application/vnd.garmin.tcx+xml")
                    },
                )
                if response.status_code >= 300:
                    raise SystemExit(f"import failed on {day}: HTTP {response.status_code}")
                count += 1
            day += timedelta(days=1)
        print(f"imported {count} synthetic runs")
        items = client.get("/api/v1/activities", params={"limit": 100}).json()["data"]["items"]
        return next(item["id"] for item in items if item["title"] == DETAIL_ROUTE)


def apply(out: Path) -> None:
    from PIL import Image

    for source, (target, size) in ASSET_MAP.items():
        image = Image.open(out / source).convert("RGB")
        if size:
            image = image.resize(size, Image.LANCZOS)
        image.save(ASSETS / target, optimize=True)
        print(f"docs/assets/{target}")


def main() -> int:
    sys.stdout.reconfigure(line_buffering=True)
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT, help="capture directory")
    parser.add_argument("--apply", action="store_true", help="write the README set to docs/assets")
    parser.add_argument(
        "--skip-build", action="store_true", help="reuse the existing frontend/build"
    )
    args = parser.parse_args()

    pg_bin = Path(os.environ.get("PG_BIN", "/opt/homebrew/opt/postgresql@18/bin"))
    node_env, node_dir = load_verify().node_path()
    if node_dir == "missing":
        raise SystemExit("Node 24 not found; install node@24 or set RUNNOTE_NODE_BIN")
    if not (pg_bin / "initdb").exists():
        raise SystemExit(f"initdb not found in {pg_bin}; set PG_BIN")
    env = {**os.environ, **node_env}
    out = args.out.resolve()
    out.mkdir(parents=True, exist_ok=True)

    work = Path(tempfile.mkdtemp(prefix="runnote-shots-"))
    data, processes, ok = work / "pg", [], False
    pg, api_port, web_port = free_port(), free_port(), free_port()
    url = f"postgresql+psycopg://shots@127.0.0.1:{pg}/{DB}"
    api, origin = f"http://127.0.0.1:{api_port}", f"http://127.0.0.1:{web_port}"
    try:
        quiet = {"check": True, "stdout": subprocess.DEVNULL}
        subprocess.run(
            [
                pg_bin / "initdb",
                "-D",
                data,
                "-U",
                "shots",
                "--auth=trust",
                "-E",
                "UTF8",
                "--locale=C",
            ],
            **quiet,
        )
        # TCP only: socket paths under a temp directory can exceed the 103-byte limit.
        options = f"-p {pg} -k '' -c listen_addresses=127.0.0.1"
        subprocess.run(
            [pg_bin / "pg_ctl", "-D", data, "-o", options, "-l", work / "pg.log", "-w", "start"],
            **quiet,
        )
        psql = [pg_bin / "psql", "-X", "-q", "-h", "127.0.0.1", "-p", str(pg), "-U", "shots"]
        subprocess.run([*psql, "-d", "postgres", "-c", f"create database {DB}"], check=True)
        subprocess.run([*psql, "-d", DB, "-c", "create extension postgis"], check=True)
        db_env = {**env, "DATABASE_URL": url}
        subprocess.run([VENV / "alembic", "upgrade", "head"], cwd=BACKEND, env=db_env, **quiet)

        owner_env = {
            **db_env,
            "TEST_DATABASE_URL": url,
            "TEST_DATABASE_ALLOWED_TARGETS": f"127.0.0.1:{pg}/{DB}",
            "RUNNOTE_E2E_OWNER": json.dumps(OWNER),
        }
        subprocess.run(
            [VENV / "python", "-m", "tests.e2e_accounts"], cwd=BACKEND, env=owner_env, check=True
        )
        serve = (
            "import uvicorn; from app.main import create_app; "
            "from app.core.config import Settings; "
            f'uvicorn.run(create_app(Settings(_env_file=None)), host="127.0.0.1", port={api_port})'
        )
        backend_env = {
            **db_env,
            "APP_ENV": "test",
            "SITE_ORIGIN": origin,
            "SITE_OWNER_EMAIL": OWNER["email"],
            "AUTH_RATE_HASH_KEY": secrets.token_hex(48),
        }
        backend_log = (work / "backend.log").open("w")
        processes.append(
            subprocess.Popen(
                [VENV / "python", "-c", serve],
                cwd=BACKEND,
                env=backend_env,
                stdout=backend_log,
                stderr=subprocess.STDOUT,
            )
        )
        wait_for(f"{api}/api/v1/health/ready", processes[-1], work / "backend.log")
        detail = seed(api, origin)

        if not args.skip_build:
            subprocess.run(
                ["pnpm", "build"], cwd=FRONTEND, env=env, check=True, stdout=subprocess.DEVNULL
            )
        web_env = {**env, "INTERNAL_API_BASE_URL": api, "HOST": "127.0.0.1", "PORT": str(web_port)}
        web_log = (work / "web.log").open("w")
        processes.append(
            subprocess.Popen(
                ["node", "scripts/start-node-local.mjs"],
                cwd=FRONTEND,
                env=web_env,
                stdout=web_log,
                stderr=subprocess.STDOUT,
            )
        )
        wait_for(f"{origin}/admin", processes[-1], work / "web.log")

        config = {
            "frontend": str(FRONTEND),
            "origin": origin,
            "out": str(out),
            "detail": detail,
            "owner": {"email": OWNER["email"], "password": OWNER["password"]},
        }
        subprocess.run(["node", HERE / "capture.mjs", json.dumps(config)], env=env, check=True)
        if args.apply:
            apply(out)
        print(f"captures in {out}")
        ok = True
    finally:
        for process in reversed(processes):
            process.terminate()
            process.wait(timeout=20)
        if data.exists():
            subprocess.run(
                [pg_bin / "pg_ctl", "-D", data, "-m", "fast", "stop"],
                stdout=subprocess.DEVNULL,
                check=False,
            )
        if ok:
            shutil.rmtree(work, ignore_errors=True)
        else:
            print(f"failed; logs kept in {work}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
