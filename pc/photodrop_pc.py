"""
PhotoDrop for Windows
Photos you share from your phone (Share -> PhotoDrop -> date) arrive here by themselves:
    Pictures\\PhotoDrop\\<date>\\photo.jpg
Then copy them like any normal file (select, Ctrl+C, Ctrl+V).
"""

import json
import os
import subprocess
import sys
import threading
import time
import tkinter as tk
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from tkinter import ttk

URL = "https://lfyivbmwdgovvmbkxnqv.supabase.co"
KEY = "sb_publishable_lQvZkU-cNR2DyqF7uAbBzA_JMpW1KBq"
BUCKET = "photodrop"
DOMAIN = "adcc-qs.app"
CHECK_EVERY = 10  # seconds

HOME = Path.home()
FOLDER = HOME / "Pictures" / "PhotoDrop"
APPDATA = Path(os.environ.get("APPDATA", HOME)) / "PhotoDrop"
STATE = APPDATA / "state.json"
STARTUP = Path(os.environ.get("APPDATA", HOME)) / "Microsoft" / "Windows" / "Start Menu" / "Programs" / "Startup" / "PhotoDrop.cmd"


# ---------------------------------------------------------------- cloud
def http(method, path, token=None, body=None, raw=False):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(URL + path, data=data, method=method)
    req.add_header("apikey", KEY)
    req.add_header("Authorization", "Bearer " + (token or KEY))
    if data is not None:
        req.add_header("Content-Type", "application/json")
    with urllib.request.urlopen(req, timeout=120) as r:
        out = r.read()
    return out if raw else json.loads(out or b"null")


def load_state():
    try:
        return json.loads(STATE.read_text())
    except Exception:
        return {}


def save_state(s):
    APPDATA.mkdir(parents=True, exist_ok=True)
    STATE.write_text(json.dumps(s))


def login(user, password):
    u = user.strip().lower()
    email = u if "@" in u else f"{u}@{DOMAIN}"
    j = http("POST", "/auth/v1/token?grant_type=password", body={"email": email, "password": password})
    return {"refresh": j["refresh_token"], "access": j["access_token"], "uid": j["user"]["id"],
            "user": u.split("@")[0], "expires": time.time() + j.get("expires_in", 3600) - 60}


def access_token(s):
    if time.time() < s.get("expires", 0):
        return s["access"]
    j = http("POST", "/auth/v1/token?grant_type=refresh_token", body={"refresh_token": s["refresh"]})
    s.update(refresh=j["refresh_token"], access=j["access_token"], expires=time.time() + j.get("expires_in", 3600) - 60)
    save_state(s)
    return s["access"]


def list_dir(token, prefix):
    items, off = [], 0
    while True:
        page = http("POST", f"/storage/v1/object/list/{BUCKET}", token,
                    {"prefix": prefix, "limit": 1000, "offset": off, "sortBy": {"column": "name", "order": "asc"}})
        items += page
        if len(page) < 1000:
            return items
        off += 1000


def sync(s, log):
    """Download every photo not downloaded before. Returns number of new files."""
    tok = access_token(s)
    uid = s["uid"]
    done = set(s.get("done", []))
    new = 0
    for d in list_dir(tok, uid + "/"):
        if d.get("id") is not None:  # a file directly in the user folder; skip
            continue
        date = d["name"]
        for f in list_dir(tok, f"{uid}/{date}/"):
            if f.get("id") is None or f["name"] == ".emptyFolderPlaceholder":
                continue
            path = f"{uid}/{date}/{f['name']}"
            if path in done:
                continue
            data = http("GET", f"/storage/v1/object/authenticated/{BUCKET}/" + urllib.parse.quote(path), tok, raw=True)
            folder = FOLDER / date
            folder.mkdir(parents=True, exist_ok=True)
            dest = folder / f["name"]
            n = 1
            while dest.exists():
                dest = folder / f"{Path(f['name']).stem}_{n}{Path(f['name']).suffix}"
                n += 1
            dest.write_bytes(data)
            done.add(path)
            s["done"] = sorted(done)
            save_state(s)  # remember straight away, so a moved/deleted file is never downloaded again
            new += 1
            log(f"↓ {date}\\{dest.name}")
    return new


def open_folder(p=FOLDER):
    p.mkdir(parents=True, exist_ok=True)
    if sys.platform.startswith("win"):
        os.startfile(p)
    else:
        subprocess.Popen(["xdg-open", str(p)])


# ---------------------------------------------------------------- window
class App:
    def __init__(self, root):
        self.root = root
        self.s = load_state()
        root.title("PhotoDrop")
        root.geometry("430x400")
        root.configure(bg="#ffffff")
        root.protocol("WM_DELETE_WINDOW", root.iconify)  # closing = minimise, keeps receiving photos
        self.box = tk.Frame(root, bg="#ffffff", padx=22, pady=18)
        self.box.pack(fill="both", expand=True)
        self.show()

    def clear(self):
        for w in self.box.winfo_children():
            w.destroy()

    def title(self, sub):
        tk.Label(self.box, text="📷 PhotoDrop", font=("Segoe UI", 20, "bold"), fg="#1e3a5f", bg="#ffffff").pack(anchor="w")
        tk.Label(self.box, text=sub, font=("Segoe UI", 10), fg="#64748b", bg="#ffffff").pack(anchor="w", pady=(0, 14))

    def show(self):
        self.clear()
        if not self.s.get("refresh"):
            return self.login_view()
        self.title(f"Logged in as {self.s.get('user', '')}")
        tk.Label(self.box, text="Photos from your phone arrive here by themselves:", font=("Segoe UI", 10),
                 bg="#ffffff").pack(anchor="w")
        tk.Label(self.box, text=str(FOLDER), font=("Segoe UI", 10, "bold"), bg="#ffffff", wraplength=380,
                 justify="left").pack(anchor="w", pady=(0, 10))
        tk.Button(self.box, text="📂  Open PhotoDrop folder", font=("Segoe UI", 12, "bold"), bg="#f5b300",
                  relief="flat", padx=10, pady=8, command=open_folder).pack(fill="x")
        self.status = tk.Label(self.box, text="Checking…", font=("Segoe UI", 10), fg="#16803d", bg="#ffffff")
        self.status.pack(anchor="w", pady=(12, 2))
        self.logbox = tk.Text(self.box, height=6, font=("Consolas", 9), relief="flat", bg="#f1f4f8")
        self.logbox.pack(fill="both", expand=True)
        row = tk.Frame(self.box, bg="#ffffff")
        row.pack(fill="x", pady=(8, 0))
        self.auto = tk.BooleanVar(value=STARTUP.exists())
        tk.Checkbutton(row, text="Start with Windows", variable=self.auto, bg="#ffffff",
                       command=self.toggle_startup).pack(side="left")
        tk.Button(row, text="Log out", relief="flat", command=self.logout).pack(side="right")
        self.running = True
        threading.Thread(target=self.loop, daemon=True).start()

    def login_view(self):
        self.title("Log in with your ADCC QS username and password")
        tk.Label(self.box, text="Username", bg="#ffffff").pack(anchor="w")
        u = ttk.Entry(self.box, font=("Segoe UI", 11))
        u.pack(fill="x", pady=(0, 8))
        tk.Label(self.box, text="Password", bg="#ffffff").pack(anchor="w")
        p = ttk.Entry(self.box, show="•", font=("Segoe UI", 11))
        p.pack(fill="x", pady=(0, 12))
        msg = tk.Label(self.box, text="", fg="#dc2626", bg="#ffffff")

        def go(*_):
            msg.config(text="Logging in…", fg="#64748b")
            self.root.update()
            try:
                self.s = login(u.get(), p.get())
                save_state(self.s)
                self.set_startup(True)
                self.show()
            except urllib.error.HTTPError:
                msg.config(text="Wrong username or password", fg="#dc2626")
            except Exception:
                msg.config(text="No internet connection", fg="#dc2626")

        tk.Button(self.box, text="Log in", font=("Segoe UI", 12, "bold"), bg="#1e3a5f", fg="#ffffff",
                  relief="flat", pady=6, command=go).pack(fill="x")
        msg.pack(pady=8)
        p.bind("<Return>", go)
        u.focus()

    def log(self, line):
        self.root.after(0, lambda: (self.logbox.insert("1.0", line + "\n")))

    def set_status(self, text, ok=True):
        self.root.after(0, lambda: self.status.config(text=text, fg="#16803d" if ok else "#dc2626"))

    def loop(self):
        first = True
        while self.running and self.s.get("refresh"):
            try:
                n = sync(self.s, self.log)
                if n:
                    self.root.after(0, lambda n=n: self.notify(n))
                if n or first:
                    self.set_status(f"✓ Up to date · {len(self.s.get('done', []))} photos received · checks every {CHECK_EVERY}s")
                first = False
            except urllib.error.HTTPError as e:
                if e.code in (400, 401):
                    self.set_status("Login expired. Log out and log in again.", False)
                else:
                    self.set_status(f"Server problem ({e.code}). Retrying…", False)
            except Exception:
                self.set_status("No internet. Retrying…", False)
            time.sleep(CHECK_EVERY)

    def notify(self, n):
        self.status.config(text=f"✓ {n} new photo{'s' if n > 1 else ''} arrived")
        self.root.deiconify()
        self.root.lift()
        self.root.attributes("-topmost", True)
        self.root.after(1500, lambda: self.root.attributes("-topmost", False))

    def set_startup(self, on):
        if not getattr(sys, "frozen", False):
            return  # only for the installed .exe
        try:
            if on:
                STARTUP.parent.mkdir(parents=True, exist_ok=True)
                STARTUP.write_text(f'@start "" "{sys.executable}" --min\r\n')
            elif STARTUP.exists():
                STARTUP.unlink()
        except Exception:
            pass

    def toggle_startup(self):
        self.set_startup(self.auto.get())

    def logout(self):
        self.running = False
        self.s = {"done": self.s.get("done", [])}  # keep the list, so old photos aren't downloaded twice
        save_state(self.s)
        self.show()


if __name__ == "__main__":
    root = tk.Tk()
    App(root)
    if "--min" in sys.argv:
        root.iconify()
    root.mainloop()
