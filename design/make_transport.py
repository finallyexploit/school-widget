"""Build app/src/main/assets/transport.json from the official Khmelnytskyi timetable.

Формат: маршрут -> направления (legs) -> остановки + рейсы.
Каждый рейс — массив времён по остановкам (минуты от полуночи, 0 = нет остановки).
Так можно считать и прибытие на остановку, и время в пути от одной остановки до другой.
"""
import csv
import difflib
import io
import json
import os
import re
import time
import urllib.parse
import urllib.request

import openpyxl

HERE = os.path.dirname(os.path.abspath(__file__))
XLSX = os.path.join(HERE, "data", "rozklad.xlsx")
OSM = os.path.join(HERE, "data", "osm_stops.json")
CACHE = os.path.join(HERE, "data", "geocode_cache.json")
OUT = os.path.join(HERE, "..", "app", "src", "main", "assets", "transport.json")

ROUTES_CSV = (
    "https://data.gov.ua/dataset/ee88f057-4d22-4d20-8a6a-ceed8883dc56/resource/"
    "9cc95b61-d806-4eaf-8173-12d70c504e4d/download/routes.csv"
)

TROLLEY_PREFIXES = ("\u0422", "T")
UA = "SchoolWidget/1.0 (personal widget)"

GENERIC = {
    "\u0432\u0443\u043b", "\u0443\u043b", "\u0432\u0443\u043b\u0438\u0446\u044f", "\u0443\u043b\u0438\u0446\u0430",
    "\u043f\u0440\u043e\u0441\u043f", "\u043f\u0440\u043e\u0441\u043f\u0435\u043a\u0442",
    "\u043f\u043b\u043e\u0449\u0430", "\u043c\u0430\u0439\u0434\u0430\u043d", "\u043f\u0440\u043e\u0432\u0443\u043b\u043e\u043a",
    "\u0448\u043e\u0441\u0435", "\u0431\u0443\u043b\u044c\u0432\u0430\u0440",
}


def norm(name):
    s = name.lower().replace("\u2116", " ")
    s = s.replace("\u0430\u0441 ", "\u0430\u0432\u0442\u043e\u0441\u0442\u0430\u043d\u0446\u0456\u044f ")
    s = re.sub(r"[^0-9a-zA-Z\u0400-\u04FF]+", " ", s)
    return " ".join(w for w in s.split() if w not in GENERIC)


def load_routes_csv():
    req = urllib.request.Request(ROUTES_CSV, headers={"User-Agent": UA})
    text = urllib.request.urlopen(req, timeout=60).read().decode("utf-8-sig", "replace")
    out = {}
    for row in csv.DictReader(io.StringIO(text)):
        short = (row.get("shortName") or "").strip()
        if not short:
            continue
        uid = (row.get("uid") or "").strip()
        full = (row.get("fullName") or "").strip()
        quoted = re.search(r'"([^"]+)"', full)
        name = quoted.group(1) if quoted else full
        kind = "trolleybus" if uid.startswith(TROLLEY_PREFIXES) else "bus"
        key = short.upper()
        prev = out.get(key)
        if prev is None or (kind == "trolleybus" and prev["kind"] != "trolleybus"):
            out[key] = {"name": name.strip(), "kind": kind}
    return out


def minutes(value):
    return value.hour * 60 + value.minute


def is_back_marker(label):
    return "\u0417\u0412\u041e\u0420\u041e\u0422\u041d\u0418\u0419" in label.upper()


def parse_sheet(ws):
    legs = []
    current = []
    for row in ws.iter_rows(values_only=True):
        label = row[2]
        if not isinstance(label, str):
            continue
        label = label.strip()
        if not label or label.startswith("\u041c\u0410\u0420\u0428\u0420\u0423\u0422"):
            continue
        if is_back_marker(label):
            if current:
                legs.append(current)
            current = []
            continue
        times = [minutes(v) if hasattr(v, "hour") else 0 for v in row[3:]]
        # конечные остановки часто без времён — их всё равно оставляем в цепочке
        current.append((label, times))
    if current:
        legs.append(current)
    return legs


def leg_to_json(pairs):
    width = max(len(t) for _, t in pairs)
    padded = [(name, times + [0] * (width - len(times))) for name, times in pairs]
    trips = []
    for col in range(width):
        trip = [times[col] for _, times in padded]
        if any(trip):
            trips.append(trip)
    return {
        "stops": [{"n": name} for name, _ in padded],
        "trips": trips,
    }


def load_osm():
    if not os.path.exists(OSM):
        return {}
    raw = json.load(open(OSM, encoding="utf-8"))
    by_name = {}
    for el in raw["elements"]:
        tags = el.get("el" if False else "tags", {})
        name = tags.get("name:uk") or tags.get("name")
        if not name:
            continue
        key = norm(name)
        if key and key not in by_name:
            by_name[key] = (el["lat"], el["lon"])
    return by_name


def geocode(name):
    url = "https://nominatim.openstreetmap.org/search?" + urllib.parse.urlencode({
        "format": "jsonv2",
        "limit": 1,
        "accept-language": "uk",
        "q": name + ", \u0425\u043c\u0435\u043b\u044c\u043d\u0438\u0446\u044c\u043a\u0438\u0439",
    })
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    data = json.loads(urllib.request.urlopen(req, timeout=30).read())
    return (float(data[0]["lat"]), float(data[0]["lon"])) if data else None


def meters(a, b):
    import math
    r = 6371000.0
    la1, lo1 = math.radians(a[0]), math.radians(a[1])
    la2, lo2 = math.radians(b[0]), math.radians(b[1])
    h = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2
    return 2 * r * math.asin(min(1.0, math.sqrt(h)))


def lerp(a, b, t):
    return (a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)


def clean_and_fill(coords):
    """Убирает выбросы и достраивает координаты по последовательности остановок."""
    n = len(coords)
    kept = []
    for i in range(n):
        if coords[i] is None:
            continue
        if not kept:
            kept.append(i)
            continue
        j = kept[-1]
        distance = meters(coords[j], coords[i])
        # соседние остановки не могут быть в 2.5 км друг от друга
        if distance > 2500 and i - j <= 6:
            coords[i] = None
        else:
            kept.append(i)

    known = [i for i in range(n) if coords[i] is not None]
    if not known:
        return coords

    for i in range(n):
        if coords[i] is not None:
            continue
        prev = None
        nxt = None
        for k in known:
            if k < i:
                prev = k
            elif k > i:
                nxt = k
                break
        if prev is not None and nxt is not None:
            coords[i] = lerp(coords[prev], coords[nxt], (i - prev) / (nxt - prev))
        elif prev is not None:
            before = [k for k in known if k < prev]
            a = coords[before[-1]] if before else coords[prev]
            b = coords[prev]
            span = max(1, prev - (before[-1] if before else prev - 1))
            coords[i] = lerp(a, b, (i - before[-1]) / span if before else 1.0 + (i - prev) / 3.0)
        elif nxt is not None:
            after = [k for k in known if k > nxt]
            a = coords[nxt]
            b = coords[after[0]] if after else coords[nxt]
            span = max(1, (after[0] if after else nxt + 1) - nxt)
            coords[i] = lerp(a, b, -((nxt - i) / span) if after else -(nxt - i) / 3.0)
    return coords


def attach_coords(data):
    osm = load_osm()
    cache = json.load(open(CACHE, encoding="utf-8")) if os.path.exists(CACHE) else {}
    names = sorted({s["n"] for r in data["routes"] for leg in r["legs"] for s in leg["stops"]})
    found, unknown = {}, []
    for name in names:
        key = norm(name)
        if key in osm:
            found[name] = osm[key]
        else:
            close = difflib.get_close_matches(key, osm.keys(), n=1, cutoff=0.84)
            if close:
                found[name] = osm[close[0]]
            else:
                unknown.append(name)

    for i, name in enumerate(unknown, 1):
        if name in cache:
            point = cache[name]
        else:
            try:
                point = geocode(name)
            except Exception as exc:  # noqa: BLE001
                print("  geocode error", name, exc)
                point = None
            cache[name] = point
            time.sleep(1.1)
        if point:
            found[name] = tuple(point)
        if i % 15 == 0:
            print(f"  geocoded {i}/{len(unknown)}")
    json.dump(cache, open(CACHE, "w", encoding="utf-8"), ensure_ascii=False)

    fixed = 0
    for route in data["routes"]:
        for leg in route["legs"]:
            coords = []
            for stop in leg["stops"]:
                point = found.get(stop["n"])
                coords.append((point[0], point[1]) if point else None)
            clean_and_fill(coords)
            for stop, point in zip(leg["stops"], coords):
                if point:
                    stop["lat"] = round(point[0], 6)
                    stop["lon"] = round(point[1], 6)
                    fixed += 1
    return len(found), len(names), fixed


def main():
    meta = load_routes_csv()
    wb = openpyxl.load_workbook(XLSX, read_only=True, data_only=True)
    routes = []
    trips_total = 0
    for sheet in wb.sheetnames:
        legs_raw = [leg for leg in parse_sheet(wb[sheet]) if len(leg) >= 2]
        if not legs_raw:
            continue
        info = meta.get(sheet.upper(), {"name": "\u041c\u0430\u0440\u0448\u0440\u0443\u0442 " + sheet, "kind": "bus"})
        legs = [leg_to_json(leg) for leg in legs_raw]
        trips_total += sum(len(leg["trips"]) for leg in legs)
        routes.append({
            "id": sheet.upper(),
            "short": sheet,
            "name": info["name"],
            "kind": info["kind"],
            "legs": legs,
        })

    routes.sort(key=lambda r: (r["kind"], len(r["short"]), r["short"]))
    data = {"routes": routes}
    found, total, filled = attach_coords(data)

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    json.dump(data, open(OUT, "w", encoding="utf-8"), ensure_ascii=False, separators=(",", ":"))
    print("routes:", len(routes), "legs:", sum(len(r["legs"]) for r in routes), "trips:", trips_total)
    print(f"stops: {total}, matched: {found}, coords written: {filled}, json KB: {os.path.getsize(OUT) // 1024}")
    sample = routes[0]["legs"][0]
    print("sample:", sample["stops"][0]["n"], sample["trips"][0][:6])


if __name__ == "__main__":
    main()
