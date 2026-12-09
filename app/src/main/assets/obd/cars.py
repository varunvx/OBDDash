"""Car profiles: cars/<id>.json, the active one named in cars/active.txt. Each car keeps its data in logs/<id>/."""
import json, os, glob

HERE = os.path.dirname(os.path.abspath(__file__))
CARS = os.path.join(HERE, "cars")
LOGS = os.path.join(HERE, "logs")


def ids():
    return sorted(os.path.splitext(os.path.basename(p))[0] for p in glob.glob(os.path.join(CARS, "*.json")))


def load(cid):
    with open(os.path.join(CARS, cid + ".json")) as f:
        return json.load(f)


def active_id():
    try:
        with open(os.path.join(CARS, "active.txt")) as f:
            cid = f.read().strip()
        if cid in ids():
            return cid
    except Exception:
        pass
    return (ids() or ["default"])[0]


def active():
    try:
        p = load(active_id())
    except Exception:
        return {}
    p.update(settings())          # the user's own values (e.g. fuel price) win over the shipped profile
    return p


def _settings_file(cid=None):
    # Always the real per-car folder, not the recorded drive's throwaway copy (OBD_DATA_ROOT).
    d = os.path.join(LOGS, cid or active_id())
    os.makedirs(d, exist_ok=True)
    return os.path.join(d, "settings.json")


def settings(cid=None):
    """Per-car values the user changed in the app. Kept with the car's logs, so app updates don't reset them."""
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


def set_active(cid):
    if cid not in ids():
        raise ValueError(f"no car profile {cid!r}")
    with open(os.path.join(CARS, "active.txt"), "w") as f:
        f.write(cid)


def save(profile):
    with open(os.path.join(CARS, profile["id"] + ".json"), "w") as f:
        json.dump(profile, f, indent=1, ensure_ascii=False)


def car_dir(cid=None):
    root = os.environ.get("OBD_DATA_ROOT") or LOGS        # replay mode points this at a copy of sample_data/
    d = os.path.join(root, cid or active_id())
    os.makedirs(d, exist_ok=True)
    return d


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
    """Which profile does this car look like?

    1. a profile whose saved VIN is this car's VIN;
    2. a profile all of whose rules (vin_prefix, cal_prefix) fit this car;
    3. if the active profile's rules say it is a different car, the profile with no rules
       (the owner's own car, e.g. i20.json), so a sample car's profile never sticks to a live car.
    """
    profiles = {cid: load(cid).get("match", {}) for cid in ids()}
    if vin:
        for cid, m in profiles.items():
            if m.get("vin") == vin:
                return cid
    for cid, m in profiles.items():
        if _fits(m, vin, cal_ids):
            return cid
    act = profiles.get(active_id(), {})
    if act and not _fits(act, vin, cal_ids):
        free = [cid for cid, m in profiles.items() if not m]
        if free:
            return free[0]
    return None


def learn_vin(cid, vin):
    """Remember this car's VIN in its profile (on this device only) so it is recognised next time."""
    if not vin or "•" in vin:
        return
    p = load(cid)
    if p.get("match"):
        return              # profile already has its own rules (a sample car): never re-bind it
    p["match"] = {"vin": vin}
    save(p)


def listing():
    a = active_id()
    out = []
    for cid in ids():
        p = load(cid)
        out.append({"id": cid, "name": p.get("name"), "short": p.get("short"), "variant": p.get("variant"),
                    "year": p.get("year"), "make": p.get("make"), "logo": p.get("logo"), "active": cid == a})
    return out
