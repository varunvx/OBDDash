"""Runs the unmodified dashboard server (assets/obd/obd_dashboard.py) inside the Android app."""
import os, runpy, sys, time


def run(root, args, tz=None):
    if tz:
        os.environ["TZ"] = tz
        try:
            time.tzset()
        except Exception:
            pass
    os.chdir(root)
    if root not in sys.path:
        sys.path.insert(0, root)
    script = os.path.join(root, "obd_dashboard.py")
    sys.argv = [script] + [str(a) for a in args]
    print("launcher: starting", sys.argv, flush=True)
    runpy.run_path(script, run_name="__main__")
