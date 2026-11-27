"""ReliefWeb jobs (UN OCHA). Covers most UN agency and NGO vacancies in Syria.

Uses the official API v2 when the RELIEFWEB_APPNAME secret is set (request a
free appname at https://apidoc.reliefweb.int/). Without it, falls back to the
public RSS feed of Syria jobs.
"""
import os
import re

import feedparser
from bs4 import BeautifulSoup

from ..models import RawPost
from ..extract import parse_dates
from .base import Connector, log

API = "https://api.reliefweb.int/v2/jobs"
FIELDS = ["title", "url_alias", "url", "date.created", "date.closing", "source.name", "source.shortname",
          "source.type.name", "city.name", "country.name", "career_categories.name", "type.name",
          "experience.name", "body", "body-html", "how_to_apply", "how_to_apply-html"]


def _html_to_text(html: str) -> str:
    if not html:
        return ""
    soup = BeautifulSoup(html, "lxml")
    for br in soup.find_all(["br"]):
        br.replace_with("\n")
    for blk in soup.find_all(["p", "li", "div", "h1", "h2", "h3", "h4", "tr"]):
        blk.insert_after("\n")
    return soup.get_text().replace("\xa0", " ")


class ReliefWeb(Connector):
    kind = "reliefweb"

    def fetch(self):
        appname = os.environ.get("RELIEFWEB_APPNAME") or self.cfg.get("appname")
        if appname:
            yield from self._api(appname)
        else:
            yield from self._rss()

    def _api(self, appname):
        country = self.cfg.get("country", "Syria")
        payload = {
            "limit": int(self.cfg.get("limit", 200)),
            "sort": ["date.created:desc"],
            "fields": {"include": FIELDS},
            "filter": {"field": "country", "value": country},
        }
        r = self.http.post(f"{API}?appname={appname}", json=payload)
        for it in r.json().get("data", []):
            f = it.get("fields", {})
            src = (f.get("source") or [{}])[0]
            cities = ", ".join(c.get("name", "") for c in f.get("city", []) if c.get("name"))
            countries = ", ".join(c.get("name", "") for c in f.get("country", []) if c.get("name"))
            body = _html_to_text(f.get("body-html") or f.get("body") or "")
            how = _html_to_text(f.get("how_to_apply-html") or f.get("how_to_apply") or "")
            text = body + ("\n\nHow to apply:\n" + how if how else "")
            closing = (f.get("date") or {}).get("closing")
            yield RawPost(
                source_id=self.cfg["id"], native_id=str(it.get("id")),
                url=f.get("url_alias") or f.get("url") or f"https://reliefweb.int/job/{it.get('id')}",
                text=text, title=f.get("title"), org=src.get("name"),
                org_type_hint=((src.get("type") or {}).get("name")),
                location=", ".join(x for x in (cities, countries) if x) or None,
                published=(f.get("date") or {}).get("created"),
                deadline=closing[:10] if closing else None,
                employment_type=((f.get("type") or [{}])[0]).get("name"),
                experience_hint=((f.get("experience") or [{}])[0]).get("name"),
                category_hints=[c.get("name") for c in f.get("career_categories", []) if c.get("name")],
                structured=True,
            )

    def _rss(self):
        url = self.cfg.get("rss_url", "https://reliefweb.int/jobs/rss.xml?advanced-search=%28C226%29")
        r = self.http.get(url, check_robots=False)
        feed = feedparser.parse(r.content)
        if feed.bozo and not feed.entries:
            raise RuntimeError(f"could not parse ReliefWeb RSS: {feed.bozo_exception}")
        for e in feed.entries:
            text = _html_to_text(e.get("summary") or e.get("description") or "")
            org = _label(text, ("Organization", "Source", "Organisation"))
            closing = _label(text, ("Closing date", "Deadline"))
            dl = parse_dates(closing)[0].isoformat() if closing and parse_dates(closing) else None
            loc = ", ".join(x for x in (_label(text, ("City",)), _label(text, ("Country",))) if x) or None
            pub = None
            if e.get("published_parsed"):
                import time as _t
                pub = _t.strftime("%Y-%m-%dT%H:%M:%SZ", e.published_parsed)
            link = e.get("link") or ""
            m = re.search(r"/job/(\d+)", link)
            yield RawPost(
                source_id=self.cfg["id"], native_id=m.group(1) if m else link,
                url=link, text=text, title=e.get("title"), org=org or e.get("author"),
                location=loc, published=pub, deadline=dl,
                category_hints=[t.get("term") for t in e.get("tags", []) if t.get("term")],
                structured=True,
            )
        log.info("reliefweb rss: %d entries", len(feed.entries))


def _label(text, labels):
    for lab in labels:
        m = re.search(r"(?im)^\s*" + re.escape(lab) + r"s?\s*:\s*(.+)$", text)
        if m:
            return m.group(1).strip()
    return None
