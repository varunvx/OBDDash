"""Car profiles.

- The user's own cars live in garage/<id>.json. That folder is not part of the app's bundled files,
  so app updates never touch it.
- cars/<id>.json are the bundled sample cars for the recorded drives ("sample": true). They are only
  offered while a recorded drive plays.
- cars/active.txt names the car in use. Each car keeps its trips and logs in logs/<id>/.

A profile:
  {"id", "name" (nickname), "make", "model", "variant", "year", "fuel" (petrol/diesel/cng/lpg/hybrid),
   "engine_cc", "cylinders", "tank" (litres, or kg for CNG), "fuel_price", "currency",
   "match": {"vin": ...} (set on this phone only), "preset" (id from cars_presets.json)}
normalise() adds the older derived keys (short, engine, fuel_tank, displacement_l, ...) the engine uses.
"""
import json, os, glob, re, shutil, time

HERE = os.path.dirname(os.path.abspath(__file__))
CARS = os.path.join(HERE, "cars")          # bundled samples (replaced on every app update)
GARAGE = os.path.join(HERE, "garage")      # the user's cars (never replaced)
LOGS = os.path.join(HERE, "logs")
PRESETS = os.path.join(HERE, "cars_presets.json")
UNKNOWN = "car"                            # id used until the first car is set up

FUELS = {
    # stoichiometric air-fuel ratio, density kg/L, unit the fuel is sold in
    "petrol": {"afr": 14.7, "density": 0.745, "unit": "L"},
    "hybrid": {"afr": 14.7, "density": 0.745, "unit": "L"},
    "diesel": {"afr": 14.5, "density": 0.832, "unit": "L"},
    "lpg":    {"afr": 15.5, "density": 0.54,  "unit": "L"},
    "cng":    {"afr": 17.2, "density": None,  "unit": "kg"},
}


def _read(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def _write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=1, ensure_ascii=False)
    os.replace(tmp, path)


def _ids(folder):
    return sorted(os.path.splitext(os.path.basename(p))[0] for p in glob.glob(os.path.join(folder, "*.json")))


def sample_ids():
    out = []
    for cid in _ids(CARS):
        try:
            if _read(os.path.join(CARS, cid + ".json")).get("sample"):
                out.append(cid)
        except Exception:
            pass
    return out


def user_ids():
    migrate()
    return _ids(GARAGE)


def replaying():
    return bool(os.environ.get("OBD_DATA_ROOT"))


def ids():
    """Profiles that can be active now: the user's cars, plus the samples during a recorded drive."""
    return user_ids() + (sample_ids() if replaying() else [])


def _path(cid):
    g = os.path.join(GARAGE, cid + ".json")
    return g if os.path.exists(g) else os.path.join(CARS, cid + ".json")


def load(cid):
    if cid == UNKNOWN and not os.path.exists(os.path.join(GARAGE, cid + ".json")):
        return normalise({"id": UNKNOWN, "name": "Your car", "fuel": "petrol", "unset": True})
    return normalise(_read(_path(cid)))


def active_id():
    try:
        with open(os.path.join(CARS, "active.txt")) as f:
            cid = f.read().strip()
        if cid in ids():
            return cid
    except Exception:
        pass
    try:                                   # after a recorded drive: back to the user's own last car
        with open(os.path.join(CARS, "active_user.txt")) as f:
            cid = f.read().strip()
        if cid in user_ids():
            return cid
    except Exception:
        pass
    return (user_ids() or [UNKNOWN])[0]


def active():
    try:
        p = load(active_id())
    except Exception:
        return load(UNKNOWN)
    if p.get("sample"):
        p.update(settings())          # e.g. fuel price changed while a recorded drive plays
    return p


def set_active(cid):
    if cid not in ids() and cid != UNKNOWN:
        raise ValueError(f"no car profile {cid!r}")
    os.makedirs(CARS, exist_ok=True)
    with open(os.path.join(CARS, "active.txt"), "w") as f:
        f.write(cid)
    if cid in user_ids():
        remember_user(cid)


def remember_user(cid):
    """The user's own car to go back to after a recorded drive."""
    os.makedirs(CARS, exist_ok=True)
    with open(os.path.join(CARS, "active_user.txt"), "w") as f:
        f.write(cid)


# ---- profile shape ----

def _num(v, kind=float):
    try:
        return kind(float(v)) if v not in (None, "") else None
    except (TypeError, ValueError):
        return None


def normalise(p):
    """Fill the derived keys from the editable ones (and the other way round for old profiles)."""
    p = dict(p)
    fuel = (p.get("fuel") or "").lower()
    if not fuel:
        text = " ".join(str(p.get(k) or "") for k in ("variant", "engine", "name")).lower()
        fuel = next((f for f in ("diesel", "cng", "lpg", "hybrid") if f in text), "petrol")
    p["fuel"] = fuel if fuel in FUELS else "petrol"
    cc = _num(p.get("engine_cc"), int)
    if cc is None and _num(p.get("displacement_l")):
        cc = int(round(float(p["displacement_l"]) * 1000))
    if cc is None:
        m = re.search(r"([\d,]{3,5})\s*cc", str(p.get("engine") or ""))
        cc = int(m.group(1).replace(",", "")) if m else None
    p["engine_cc"] = cc
    if p.get("cylinders") is None and p.get("engine"):
        m = re.search(r"(\d+)\s*cylinders?", p["engine"])
        p["cylinders"] = int(m.group(1)) if m else None
    if p.get("tank") is None and p.get("fuel_tank"):
        m = re.search(r"([\d.]+)", str(p["fuel_tank"]))
        p["tank"] = float(m.group(1)) if m else None
    unit = FUELS[p["fuel"]]["unit"]
    p["fuel_unit"] = unit
    if not p.get("model"):
        p["model"] = p.get("short")
    if not p.get("name"):
        p["name"] = " ".join(x for x in (p.get("make"), p.get("model")) if x) or "My car"
    p["short"] = p.get("model") or p.get("name") or "Car"
    p["displacement_l"] = round(cc / 1000.0, 3) if cc else 1.2
    if p.get("volumetric_efficiency") is None:
        p["volumetric_efficiency"] = 0.85
    p.setdefault("currency", "₹")
    if p.get("fuel_price") is None:
        p["fuel_price"] = 100.0
    if cc or p.get("cylinders"):
        parts = [f"{cc:,} cc" if cc else None, f"{p['cylinders']} cylinders" if p.get("cylinders") else None,
                 "CNG" if p["fuel"] == "cng" else "LPG" if p["fuel"] == "lpg" else p["fuel"].capitalize()]
        p["engine"] = " · ".join(x for x in parts if x)
    if p.get("tank"):
        p["fuel_tank"] = f"{p['tank']:g} {'kg' if unit == 'kg' else 'litres'}"
    p.setdefault("match", {})
    return p


EDITABLE = ("name", "make", "model", "variant", "year", "fuel", "engine_cc", "cylinders", "tank",
            "fuel_price", "currency", "preset", "logo")


def _slug(text):
    s = re.sub(r"[^a-z0-9]+", "-", (text or "car").lower()).strip("-")[:24] or "car"
    base, n = s, 2
    while os.path.exists(os.path.join(GARAGE, s + ".json")) or s in sample_ids() or s in ("replay", UNKNOWN):
        s, n = f"{base}-{n}", n + 1
    return s


def save_user(data):
    """Create or update one of the user's cars from the setup screen. Returns the saved profile."""
    data = data or {}
    cid = data.get("id")
    if cid and os.path.exists(os.path.join(GARAGE, cid + ".json")):
        p = _read(os.path.join(GARAGE, cid + ".json"))
    else:
        cid = _slug(data.get("model") or data.get("name"))
        p = {"id": cid, "created": time.time()}
    for k in EDITABLE:
        if k in data:
            p[k] = data[k]
    for k, kind in (("year", int), ("engine_cc", int), ("cylinders", int), ("tank", float), ("fuel_price", float)):
        if k in p:
            p[k] = _num(p[k], kind)
    if "vin" in data:                      # link to (or unlink from) a VIN; kept on this phone only
        vin = (data.get("vin") or "").strip().upper()
        if vin:
            for other in _ids(GARAGE):     # one VIN belongs to one car
                if other != cid:
                    o = _read(os.path.join(GARAGE, other + ".json"))
                    if (o.get("match") or {}).get("vin") == vin:
                        o["match"] = {}
                        _write(os.path.join(GARAGE, other + ".json"), o)
        p["match"] = {"vin": vin} if vin else {}
    for k in ("short", "engine", "fuel_tank", "displacement_l", "fuel_unit", "sample", "source", "unset"):
        p.pop(k, None)                     # derived on load
    p["id"] = cid
    p["updated"] = time.time()
    first = not user_ids()
    _write(os.path.join(GARAGE, cid + ".json"), p)
    if first and os.path.isdir(os.path.join(LOGS, UNKNOWN)) and not os.path.exists(os.path.join(LOGS, cid)):
        shutil.move(os.path.join(LOGS, UNKNOWN), os.path.join(LOGS, cid))   # trips made before the setup
    return load(cid)


def update(cid, **values):
    """Change stored values of a car (e.g. fuel price, learned VE). Samples keep theirs in settings."""
    g = os.path.join(GARAGE, cid + ".json")
    if os.path.exists(g):
        p = _read(g)
        p.update(values)
        _write(g, p)
    else:
        for k, v in values.items():
            set_setting(k, v, cid)


def delete_user(cid):
    """Remove a car profile. Its trips stay in logs/<id>/."""
    g = os.path.join(GARAGE, cid + ".json")
    if not os.path.exists(g):
        raise ValueError(f"no car {cid!r}")
    os.remove(g)


# ---- migration of the old bundled-profile layout ----

_migrated = False


def migrate():
    """Before garage/ existed the owner's car was a bundled profile with no "sample" flag (e.g. cars/i20.json),
    its fuel price in logs/<id>/settings.json. Move each such car that was used on this phone into garage/."""
    global _migrated
    if _migrated:
        return
    _migrated = True
    if _ids(GARAGE):
        return
    try:
        with open(os.path.join(CARS, "active.txt")) as f:
            act = f.read().strip()
    except Exception:
        act = None
    for cid in _ids(CARS):
        try:
            p = _read(os.path.join(CARS, cid + ".json"))
        except Exception:
            continue
        if p.get("sample") or cid in ("creta", "swift"):
            continue
        if not (os.path.isdir(os.path.join(LOGS, cid)) or cid == act):
            continue
        p.update(settings(cid))
        p = normalise(p)
        keep = {k: p.get(k) for k in EDITABLE if p.get(k) is not None}
        keep.update(id=cid, match=p.get("match") or {}, volumetric_efficiency=p.get("volumetric_efficiency"),
                    migrated=time.time())
        _write(os.path.join(GARAGE, cid + ".json"), keep)
        os.remove(os.path.join(CARS, cid + ".json"))


# ---- per-car settings (used for the samples; older data) ----

def _settings_file(cid=None):
    # Always the real per-car folder, not the recorded drive's throwaway copy (OBD_DATA_ROOT).
    d = os.path.join(LOGS, cid or active_id())
    os.makedirs(d, exist_ok=True)
    return os.path.join(d, "settings.json")


def settings(cid=None):
    try:
        with open(_settings_file(cid), encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {}


def set_setting(key, value, cid=None):
    s = settings(cid)
    s[key] = value
    with open(_settings_file(cid), "w", encoding="utf-8") as f:
        json.dump(s, f, indent=1)


def save(profile):
    """Older callers: store a whole profile's editable values."""
    update(profile["id"], **{k: v for k, v in profile.items() if k in EDITABLE or k == "volumetric_efficiency"})


def car_dir(cid=None):
    root = os.environ.get("OBD_DATA_ROOT") or LOGS        # replay mode points this at a copy of sample_data/
    d = os.path.join(root, cid or active_id())
    os.makedirs(d, exist_ok=True)
    return d


# ---- recognising the car ----

def _fits(m, vin, cal_ids):
    """True when every rule in a profile's "match" block agrees with this car."""
    if not m:
        return False
    if m.get("vin") and m["vin"] != vin:
        return False
    if m.get("vin_prefix") and not (vin and vin.startswith(m["vin_prefix"])):
        return False
    if m.get("cal_prefix") and not any((c or "").startswith(m["cal_prefix"]) for c in cal_ids or ()):
        return False
    return True


def match(vin=None, cal_ids=()):
    """Which profile is this car? A user car linked to this VIN; during a recorded drive also a sample
    whose rules fit. None when nothing is linked (the caller then links the active car or asks the user)."""
    profiles = {cid: (load(cid).get("match") or {}) for cid in ids()}
    if vin:
        for cid, m in profiles.items():
            if m.get("vin") == vin:
                return cid
    if replaying():
        for cid, m in profiles.items():
            if _fits(m, vin, cal_ids):
                return cid
    return None


def learn_vin(cid, vin):
    """Link the user's active car to this VIN (on this phone only) if it has none yet.
    False when that car is already linked to a different VIN (so this is another car)."""
    if not vin or "•" in vin or not os.path.exists(os.path.join(GARAGE, cid + ".json")):
        return True
    p = _read(os.path.join(GARAGE, cid + ".json"))
    linked = (p.get("match") or {}).get("vin")
    if linked:
        return linked == vin
    p["match"] = {"vin": vin}
    _write(os.path.join(GARAGE, cid + ".json"), p)
    return True


def listing():
    a = active_id()
    out = []
    for cid in ids():
        p = load(cid)
        out.append({"id": cid, "name": p.get("name"), "short": p.get("short"), "make": p.get("make"),
                    "model": p.get("model"), "variant": p.get("variant"), "year": p.get("year"),
                    "fuel": p.get("fuel"), "logo": p.get("logo"), "sample": bool(p.get("sample")),
                    "linked": bool((p.get("match") or {}).get("vin")), "active": cid == a})
    return out


def full(cid):
    """One profile for the edit screen, without the VIN itself."""
    p = load(cid)
    p["linked"] = bool((p.get("match") or {}).get("vin"))
    p.pop("match", None)
    return p


def presets():
    try:
        return _read(PRESETS)
    except Exception:
        return {"cars": []}
