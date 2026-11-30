#!/usr/bin/env python3
"""
Collects the Ford repair guides from AUTODOC Club for Ford ServiceBook (used with AUTODOC's permission).

    python autodoc.py discover   OUT_DIR   # saves a few pages (HTML, screenshot, links) to work out the site's layout
    python autodoc.py inventory  OUT_DIR   # lists every Ford guide: model, generation, category, PDF link, video link
    python autodoc.py download   OUT_DIR   # downloads the PDFs from OUT_DIR/inventory.json and writes index.json
    python autodoc.py all        OUT_DIR   # inventory, then download, then packs OUT_DIR/guides.tar for the app build

On a PC (see run-on-windows.bat) set HEADED=1: a visible browser opens, you log in and get past any
"checking you're not a robot" page yourself, and the script carries on. The browser profile is kept,
so you normally only do that once. On GitHub, login details come from AUTODOC_EMAIL / AUTODOC_PASSWORD.
It is deliberately slow and polite: one page at a time, with a pause between pages, and it skips
anything it already has, so a run that's stopped part-way can carry on later.
"""
import json
import os
import random
import re
import sys
import time
from pathlib import Path
from urllib.parse import urljoin, urlparse

from playwright.sync_api import TimeoutError as PWTimeout
from playwright.sync_api import sync_playwright

BASE = "https://club.autodoc.co.uk"
START = f"{BASE}/manuals/ford"
PAUSE = (2.0, 4.0)          # seconds between pages
MAX_PAGES = int(os.environ.get("MAX_PAGES", "6000"))
HEADED = os.environ.get("HEADED") == "1"
CHANNEL = os.environ.get("BROWSER_CHANNEL", "")      # "msedge" or "chrome" to use the installed browser
UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

# Guide pages end in a number: /manuals/how-to-change-...-19182
GUIDE_RE = re.compile(r"^/manuals/[a-z0-9-]+-\d+/?$")
# Ford listing pages: /manuals/ford/<model>[/<generation>] and /manuals/<group>/<part>/ford/<model>
FORD_LIST_RE = re.compile(r"^/manuals/(?:[a-z0-9-]+/){0,2}ford(?:/[a-z0-9-]+){0,2}/?$")
MODEL_RE = re.compile(r"/ford/([a-z0-9-]+)(?:/([a-z0-9-]+))?/?$")


def pause():
    time.sleep(random.uniform(*PAUSE))


def log(*a):
    print(*a, flush=True)


# ------------------------------------------------------------------ browser

class Site:
    def __init__(self, pw, out: Path):
        self.out = out
        self.count = 0
        self.logged_in = False
        if HEADED:
            # A normal, visible browser window with its own saved profile (cookies survive between runs).
            # The profile folder must be a full path, or Edge/Chrome close straight away on Windows.
            profile = str((out / "browser-profile").resolve())
            try:
                self.ctx = pw.chromium.launch_persistent_context(
                    profile, headless=False, channel=CHANNEL or None,
                    locale="en-GB", accept_downloads=True, viewport=None,
                )
            except Exception as e:
                if not CHANNEL:
                    raise
                log(f"Couldn't start {CHANNEL} ({str(e).splitlines()[0]}).")
                log("Using Playwright's own Chromium instead (downloading it the first time)...")
                import subprocess
                subprocess.run([sys.executable, "-m", "playwright", "install", "chromium"], check=True)
                self.ctx = pw.chromium.launch_persistent_context(
                    str((out / "browser-profile-chromium").resolve()), headless=False,
                    locale="en-GB", accept_downloads=True, viewport=None,
                )
        else:
            browser = pw.chromium.launch(headless=True)
            self.ctx = browser.new_context(user_agent=UA, locale="en-GB", accept_downloads=True)
        self.page = self.ctx.pages[0] if self.ctx.pages else self.ctx.new_page()

    def close(self):
        self.ctx.close()

    def blocked(self) -> bool:
        try:
            return "just a moment" in self.page.title().lower() or self.page.locator("#challenge-form, #cf-challenge-running").count() > 0
        except Exception:
            return False

    def wait_for_person(self):
        """Security check on screen: wait for the person at the PC to deal with it."""
        if not HEADED:
            raise RuntimeError("The site is showing a security check. Run this on your PC with HEADED=1.")
        log("\n*** The website is checking you're not a robot. Please complete it in the browser window. ***")
        for _ in range(600):
            time.sleep(1)
            if not self.blocked():
                log("Thanks - carrying on.\n")
                time.sleep(2)
                return
        raise RuntimeError("The security check wasn't completed within 10 minutes.")

    def get(self, url: str) -> str:
        """Loads a page (with a pause first) and returns its HTML after scripts have run."""
        if self.count >= MAX_PAGES:
            raise SystemExit(f"Stopped after {MAX_PAGES} pages (MAX_PAGES).")
        pause()
        self.count += 1
        resp = self.page.goto(url, wait_until="domcontentloaded", timeout=60_000)
        try:
            self.page.wait_for_load_state("networkidle", timeout=15_000)
        except PWTimeout:
            pass
        if self.blocked():
            self.wait_for_person()
            resp = None
        self.dismiss_cookies()
        if resp is not None and resp.status >= 400:
            log(f"  {resp.status} {url}")
        return self.page.content()

    def dismiss_cookies(self):
        for label in ("Accept all", "Accept", "Allow all", "I agree", "OK"):
            try:
                btn = self.page.get_by_role("button", name=re.compile(f"^{label}$", re.I))
                if btn.count() and btn.first.is_visible():
                    btn.first.click(timeout=2000)
                    return
            except Exception:
                pass

    def links(self) -> list[dict]:
        return self.page.eval_on_selector_all(
            "a[href], [data-href], iframe[src], source[src], video[src]",
            """els => els.map(e => ({
                tag: e.tagName.toLowerCase(),
                href: e.getAttribute('href') || e.getAttribute('data-href') || e.getAttribute('src') || '',
                text: (e.innerText || e.getAttribute('title') || e.getAttribute('aria-label') || '').trim().slice(0, 120)
            }))""",
        )

    def login(self) -> bool:
        if self.logged_in:
            return True
        if HEADED:
            # On a PC the person logs in themselves - simpler and more reliable than filling the form.
            self.get(BASE)
            log("\n*** In the browser window, log in to AUTODOC Club (if you aren't already). ***")
            input("    When you're logged in, come back here and press Enter... ")
            self.logged_in = True
            return True
        email, password = os.environ.get("AUTODOC_EMAIL"), os.environ.get("AUTODOC_PASSWORD")
        if not email or not password:
            log("No AUTODOC_EMAIL / AUTODOC_PASSWORD set - carrying on without logging in.")
            return False
        self.get(BASE)
        # Open the login form: try a login link/button, then a few likely addresses.
        opened = False
        for name in ("Log in", "Login", "Sign in"):
            try:
                el = self.page.get_by_role("link", name=re.compile(name, re.I)).or_(self.page.get_by_role("button", name=re.compile(name, re.I)))
                if el.count():
                    el.first.click(timeout=5000)
                    self.page.wait_for_timeout(3000)
                    opened = self.page.locator("input[type=password]").count() > 0
                    if opened:
                        break
            except Exception:
                pass
        if not opened:
            for path in ("/login", "/auth/login", "/signin"):
                self.get(BASE + path)
                if self.page.locator("input[type=password]").count():
                    opened = True
                    break
        if not opened:
            self.page.screenshot(path=str(self.out / "login-not-found.png"), full_page=True)
            log("Couldn't find the login form (see login-not-found.png).")
            return False
        try:
            self.page.locator("input[type=email], input[name*=mail i], input[name*=login i]").first.fill(email)
            self.page.locator("input[type=password]").first.fill(password)
            self.page.locator("input[type=password]").first.press("Enter")
            self.page.wait_for_timeout(6000)
        except Exception as e:
            log(f"Login form error: {e}")
        ok = self.page.locator("input[type=password]").count() == 0
        self.page.screenshot(path=str(self.out / ("login-ok.png" if ok else "login-failed.png")), full_page=True)
        log("Logged in." if ok else "Login didn't seem to work (see login-failed.png).")
        return ok


def path_of(url: str) -> str:
    p = urlparse(url)
    return p.path if p.netloc in ("", urlparse(BASE).netloc) else ""


def absolute(href: str) -> str:
    return urljoin(BASE + "/", href)


# ------------------------------------------------------------------ discover

def discover(site: Site, out: Path):
    """Saves a handful of representative pages so the scraper can be tuned to the real layout."""
    pages = {
        "ford": START,
        "model-s-max": f"{BASE}/manuals/ford/s-max",
        "generation-s-max-wa6": f"{BASE}/manuals/ford/s-max/s-max-wa6",
        "category-engine-oil-s-max": f"{BASE}/manuals/oils-and-fluids/engine-oil/ford/s-max",
    }
    found_guide = None
    for name, url in pages.items():
        save_page(site, out, name, url)
        if not found_guide:
            found_guide = next((absolute(l["href"]) for l in site.links() if GUIDE_RE.match(path_of(absolute(l["href"])))), None)
    if found_guide:
        save_page(site, out, "guide", found_guide)
    logged_in = site.login()
    if found_guide and logged_in:
        save_page(site, out, "guide-logged-in", found_guide)
        try_pdf(site, out / "sample.pdf")


def save_page(site: Site, out: Path, name: str, url: str):
    log(f"Saving {name}: {url}")
    html = site.get(url)
    (out / f"{name}.html").write_text(html, encoding="utf-8")
    (out / f"{name}.links.json").write_text(json.dumps({"url": site.page.url, "links": site.links()}, indent=1), encoding="utf-8")
    site.page.screenshot(path=str(out / f"{name}.png"), full_page=True)


# ------------------------------------------------------------------ inventory

def inventory(site: Site, out: Path):
    site.login()
    seen_lists, queue, guides, models = load_inventory(out)

    # 1. Walk the Ford listing pages, collecting guide links.
    while queue:
        url = queue.pop(0)
        p = path_of(url).rstrip("/")
        if p in seen_lists:
            continue
        seen_lists.add(p)
        log(f"[list {len(seen_lists)}] {p}  (guides so far: {len(guides)})")
        try:
            site.get(url)
        except SystemExit:
            raise
        except Exception as e:
            log(f"  failed: {e}")
            continue
        m = MODEL_RE.search(p)
        model, gen = (m.group(1), m.group(2)) if m else ("", None)
        for link in site.links():
            href = absolute(link["href"])
            lp = path_of(href).rstrip("/")
            if not lp:
                continue
            if GUIDE_RE.match(lp + "/") or GUIDE_RE.match(lp):
                g = guides.setdefault(lp, {"url": BASE + lp, "title": link["text"], "model": model, "generation": gen or "", "category": ""})
                if not g["title"] and link["text"]:
                    g["title"] = link["text"]
                if not g["generation"] and gen:
                    g["generation"] = gen
            elif FORD_LIST_RE.match(lp) and lp not in seen_lists:
                queue.append(BASE + lp)
                mm = MODEL_RE.search(lp)
                if mm and lp.startswith("/manuals/ford/"):
                    entry = models.setdefault(mm.group(1), {"id": mm.group(1), "name": "", "generations": {}})
                    if mm.group(2):
                        entry["generations"].setdefault(mm.group(2), {"id": mm.group(2), "name": link["text"], "years": ""})
                    elif not entry["name"]:
                        entry["name"] = link["text"]
        if len(seen_lists) % 10 == 0:
            save_inventory(out, guides, models, seen_lists, queue)
    save_inventory(out, guides, models, seen_lists, queue)

    # 2. Visit each guide: title, category, PDF and video links.
    for i, (p, g) in enumerate(sorted(guides.items())):
        if g.get("checked"):
            continue
        log(f"[guide {i + 1}/{len(guides)}] {p}")
        try:
            site.get(g["url"])
            g.update(read_guide(site))
            g["checked"] = True
        except SystemExit:
            save_inventory(out, guides, models, seen_lists, queue)
            raise
        except Exception as e:
            log(f"  failed: {e}")
        if i % 25 == 0:
            save_inventory(out, guides, models, seen_lists, queue)
    save_inventory(out, guides, models, seen_lists, queue)
    ford = [g for g in guides.values() if "ford" in (g["url"] + g["title"]).lower()]
    log(f"\nDone: {len(guides)} guides found, {len(ford)} mention Ford, {sum(1 for g in ford if g.get('pdf'))} with a PDF link.")


def read_guide(site: Site) -> dict:
    page = site.page
    title = (page.locator("h1").first.inner_text(timeout=3000) if page.locator("h1").count() else page.title()).strip()
    crumbs = [c.strip() for c in page.locator("nav[aria-label*=read i] a, .breadcrumbs a, [class*=breadcrumb] a").all_inner_texts()]
    links = site.links()
    pdf = next((absolute(l["href"]) for l in links if re.search(r"\.pdf(\?|$)", l["href"], re.I)), "")
    if not pdf:
        pdf = next((absolute(l["href"]) for l in links if re.search(r"pdf", l["text"] + l["href"], re.I) and l["tag"] == "a" and l["href"].startswith(("http", "/"))), "")
    video = next((l["href"] for l in links if re.search(r"youtube\.com|youtu\.be", l["href"])), "")
    if video.startswith("//"):
        video = "https:" + video
    video = re.sub(r"youtube(?:-nocookie)?\.com/embed/([\w-]+).*", r"youtube.com/watch?v=\1", video)
    return {"title": title, "category": crumbs[-2] if len(crumbs) >= 2 else "", "pdf": pdf, "video": video}


def save_inventory(out: Path, guides: dict, models: dict, seen: set, queue: list):
    data = {
        "models": [{**m, "generations": list(m["generations"].values())} for m in models.values()],
        "guides": list(guides.values()),
    }
    (out / "inventory.json").write_text(json.dumps(data, indent=1, ensure_ascii=False), encoding="utf-8")
    # Where the walk got to, so a stopped run carries on instead of starting again.
    (out / "inventory-state.json").write_text(json.dumps({"seen": sorted(seen), "queue": queue}), encoding="utf-8")


def load_inventory(out: Path):
    guides, models, seen, queue = {}, {}, set(), [START]
    inv, state = out / "inventory.json", out / "inventory-state.json"
    if inv.exists():
        data = json.loads(inv.read_text(encoding="utf-8"))
        guides = {path_of(g["url"]).rstrip("/"): g for g in data.get("guides", [])}
        models = {m["id"]: {**m, "generations": {g["id"]: g for g in m.get("generations", [])}} for m in data.get("models", [])}
    if state.exists():
        st = json.loads(state.read_text(encoding="utf-8"))
        seen, queue = set(st.get("seen", [])), st.get("queue") or []
        log(f"Carrying on: {len(seen)} listing pages done, {len(queue)} to go, {len(guides)} guides found so far.")
    return seen, queue, guides, models


# ------------------------------------------------------------------ download

def try_pdf(site: Site, dest: Path) -> bool:
    """Gets the current guide's PDF: a direct link if there is one, otherwise by clicking its PDF button."""
    links = site.links()
    pdf = next((absolute(l["href"]) for l in links if re.search(r"\.pdf(\?|$)", l["href"], re.I)), "")
    if pdf:
        resp = site.ctx.request.get(pdf, timeout=120_000)
        if resp.ok and resp.body()[:4] == b"%PDF":
            dest.write_bytes(resp.body())
            return True
    for name in (r"download.*pdf", r"pdf", r"download"):
        btn = site.page.get_by_role("link", name=re.compile(name, re.I)).or_(site.page.get_by_role("button", name=re.compile(name, re.I)))
        if not btn.count():
            continue
        try:
            with site.page.expect_download(timeout=60_000) as dl:
                btn.first.click()
            dl.value.save_as(str(dest))
            return dest.read_bytes()[:4] == b"%PDF"
        except Exception:
            continue
    return False


def download(site: Site, out: Path):
    inv = json.loads((out / "inventory.json").read_text(encoding="utf-8"))
    pdf_dir = out / "guides" / "pdf"
    pdf_dir.mkdir(parents=True, exist_ok=True)
    site.login()
    guides = [g for g in inv["guides"] if "ford" in (g["url"] + g.get("title", "")).lower()]
    index = []
    for i, g in enumerate(guides):
        gid = re.search(r"-(\d+)/?$", g["url"]).group(1)
        name = f"{gid}.pdf"
        dest = pdf_dir / name
        if not dest.exists():
            log(f"[{i + 1}/{len(guides)}] {g['title'][:80]}")
            try:
                site.get(g["url"])
                if not try_pdf(site, dest):
                    log("  no PDF")
                    dest.unlink(missing_ok=True)
                    continue
            except SystemExit:
                break
            except Exception as e:
                log(f"  failed: {e}")
                dest.unlink(missing_ok=True)
                continue
        index.append({
            "id": gid, "title": clean_title(g["title"]), "model": g["model"], "generation": g["generation"],
            "category": g.get("category", ""), "pdf": name, "video": g.get("video", ""), "url": g["url"],
        })
    models = [{**m, "name": m["name"] or m["id"]} for m in inv["models"]]
    (out / "guides" / "index.json").write_text(json.dumps({"models": models, "guides": index}, ensure_ascii=False), encoding="utf-8")
    size = sum(f.stat().st_size for f in pdf_dir.glob("*.pdf"))
    log(f"\n{len(index)} guides with PDFs, {size / 1e6:.0f} MB in total.")


def clean_title(t: str) -> str:
    t = re.sub(r"\s*[-|]\s*(AUTODOC.*|step-by-step.*|free.*|online guide.*)$", "", t, flags=re.I)
    return re.sub(r"\s+", " ", t).strip()


# ------------------------------------------------------------------

def pack(out: Path):
    """Makes guides.tar (index.json + pdf/) - the file the app build uses."""
    import tarfile
    with tarfile.open(out / "guides.tar", "w") as tar:
        for f in sorted((out / "guides").rglob("*")):
            if f.is_file():
                tar.add(f, arcname=f.relative_to(out / "guides").as_posix())
    log(f"Made {out / 'guides.tar'} ({(out / 'guides.tar').stat().st_size / 1e6:.0f} MB).")


def everything(site: Site, out: Path):
    inventory(site, out)
    download(site, out)
    pack(out)


def main():
    if len(sys.argv) != 3 or sys.argv[1] not in ("discover", "inventory", "download", "all"):
        print(__doc__)
        sys.exit(2)
    mode, out = sys.argv[1], Path(sys.argv[2]).resolve()
    out.mkdir(parents=True, exist_ok=True)
    with sync_playwright() as pw:
        site = Site(pw, out)
        try:
            {"discover": discover, "inventory": inventory, "download": download, "all": everything}[mode](site, out)
        finally:
            site.close()


if __name__ == "__main__":
    main()
