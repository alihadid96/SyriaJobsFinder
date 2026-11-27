"""Job.sy (SyriaJOB) — public vacancy listings, no account needed.

Reads the public "vacancies by city" pages, then each new vacancy's public
detail page (title, employer, city, field, job type, posted/expiry dates) and
its "Requirements" PDF when one is attached. job.sy publishes no robots.txt;
requests are spaced out and each vacancy is fetched only once.
"""
import re
from urllib.parse import urljoin

from bs4 import BeautifulSoup

from ..extract import parse_dates
from ..models import RawPost
from .base import Connector, log
from .web import pdf_text

BASE = "https://www.job.sy/"
CITIES = {1: "Damascus", 2: "Aleppo", 20: "Rif Dimashq", 9: "Lattakia", 5: "Edleb", 16: "Der Al Zour", 11: "Swedaa",
          14: "Hassakeh", 3: "Homs", 8: "Tartous", 12: "Daraa", 4: "Hamah", 13: "Rakka", 15: "Qamishli"}
CITY_FIX = {"Rif Dimashq": "Rural Damascus", "Lattakia": "Latakia", "Edleb": "Idlib", "Der Al Zour": "Deir ez-Zor",
            "Swedaa": "As-Suwayda", "Hassakeh": "Al-Hasakah", "Tartous": "Tartus", "Hamah": "Hama", "Rakka": "Raqqa"}


def _text(node):
    return re.sub(r"\s+", " ", node.get_text(" ", strip=True)).strip() if node else ""


def parse_list(html: str):
    """-> list of dicts {id, title, org, fields, posted, req_url}"""
    soup = BeautifulSoup(html, "lxml")
    out = []
    for row in soup.select("div#tableRow"):
        cells = row.find_all("div", id="tableCell", recursive=False)
        a = row.find("a", href=re.compile(r"vacancy/view\.php\?id=\d+"))
        if not a or len(cells) < 5:
            continue
        vid = re.search(r"id=(\d+)", a["href"]).group(1)
        req = row.find("a", href=re.compile(r"download\.php\?path=.+\.\w+"))
        out.append({
            "id": vid, "title": _text(a), "org": _text(cells[2]), "fields": _text(cells[3]), "posted": _text(cells[4]),
            "req_url": urljoin(BASE + "ad/", req["href"]) if req else None,
        })
    return out


def parse_view(html: str):
    soup = BeautifulSoup(html, "lxml")
    data = {}
    for row in soup.select("div#tableRow"):
        cap = row.find("div", class_="captionClass2")
        if not cap:
            continue
        cells = row.find_all("div", id="tableCell", recursive=False)
        if len(cells) >= 2:
            data[_text(cap).rstrip(":").strip().lower()] = cells[1].get_text("\n", strip=True)
    req = soup.find("a", href=re.compile(r"download\.php\?path=.+\.\w+"))
    if req:
        data["_req"] = req["href"]
    return data


class JobSy(Connector):
    kind = "jobsy"

    def fetch(self):
        seen = set(self.state.get("seen", []))
        first = not seen
        pages = int(self.cfg.get("initial_pages", 2)) if first else int(self.cfg.get("pages", 1))
        budget = int(self.cfg.get("details_per_run", 60))
        cities = self.cfg.get("cities") or list(CITIES)
        found = {}
        for cid in cities:
            for page in range(1, pages + 1):
                url = f"{BASE}ad/forCity.php?id={cid}" + (f"&page={page}" if page > 1 else "")
                try:
                    rows = parse_list(self.http.get(url, check_robots=False).text)
                except Exception as e:
                    log.warning("job.sy list %s failed: %s", url, e)
                    break
                for r in rows:
                    f = found.setdefault(r["id"], r | {"cities": []})
                    name = CITY_FIX.get(CITIES.get(cid, ""), CITIES.get(cid, ""))
                    if name and name not in f["cities"]:
                        f["cities"].append(name)
                if len(rows) < 10:
                    break
        if not found:
            raise RuntimeError("job.sy listing returned no vacancies (layout may have changed)")
        new = [f for vid, f in sorted(found.items(), key=lambda x: -int(x[0])) if vid not in seen]
        log.info("job.sy: %d listed, %d new", len(found), len(new))
        done, failed = [], set()
        for f in new[:budget]:
            view_url = f"{BASE}company/vacancy/view.php?id={f['id']}"
            try:
                d = parse_view(self.http.get(view_url, check_robots=False).text)
            except Exception as e:
                log.warning("job.sy view %s failed: %s", f["id"], e)
                failed.add(f["id"])
                continue
            req_text = ""
            req_url = f.get("req_url") or (urljoin(view_url, d["_req"]) if d.get("_req") else None)
            if req_url and req_url.lower().endswith(".pdf") and self.cfg.get("read_pdf", True):
                try:
                    req_text = pdf_text(self.http.get(req_url, check_robots=False).content)
                except Exception as e:
                    log.warning("job.sy pdf %s failed: %s", req_url, e)
            title = d.get("job title") or f["title"]
            org = d.get("to work for") or f["org"]
            city = d.get("city") or ", ".join(f["cities"])
            city = CITY_FIX.get(city, city)
            exp = d.get("expiry date")
            pub = d.get("posted on") or f["posted"]
            pd_ = parse_dates(pub)
            ed = parse_dates(exp) if exp else []
            text = "\n".join(x for x in [
                f"Job title: {title}", f"Organization: {org}", f"Location: {city}, Syria",
                f"Field of work: {d.get('field of work') or f['fields']}", f"Job type: {d.get('job type', '')}",
                f"Deadline: {exp}" if exp else "", "", d.get("about us", ""), "", req_text,
                f"\nRequirements document: {req_url}" if req_url else "",
            ] if x is not None)
            done.append(f["id"])
            yield RawPost(
                source_id=self.cfg["id"], native_id=f["id"], url=view_url, text=text, title=title, org=org,
                location=f"{city}, Syria", published=pd_[0].isoformat() + "T00:00:00Z" if pd_ else None,
                deadline=ed[0].isoformat() if ed else None, apply_url=None,
                employment_type=d.get("job type"), category_hints=[], structured=True,
            )
        # remember everything listed, except new vacancies we had no budget for yet
        pending = {f["id"] for f in new[budget:]} | failed
        self.state["seen"] = sorted((seen | set(found) | set(done)) - pending, key=int)[-3000:]
