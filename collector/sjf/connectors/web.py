"""Generic website connectors, configured entirely in sources.yml so operators
can add job boards and NGO career pages without code changes.

rss:  any RSS/Atom feed of vacancies.
html: a listing page + CSS selectors. Optional detail-page fetch, PDF support.
Both respect robots.txt.
"""
import io
import re
from urllib.parse import urljoin

import feedparser
from bs4 import BeautifulSoup

from ..models import RawPost
from .base import Connector, log
from .reliefweb import _html_to_text


class Rss(Connector):
    kind = "rss"

    def fetch(self):
        r = self.http.get(self.cfg["url"])
        feed = feedparser.parse(r.content)
        for e in feed.entries[: int(self.cfg.get("limit", 100))]:
            text = _html_to_text(e.get("summary") or e.get("description") or "")
            pub = None
            if e.get("published_parsed"):
                import time as _t
                pub = _t.strftime("%Y-%m-%dT%H:%M:%SZ", e.published_parsed)
            yield RawPost(
                source_id=self.cfg["id"], native_id=e.get("id") or e.get("link"),
                url=e.get("link"), text=(e.get("title", "") + "\n" + text),
                title=e.get("title") if self.cfg.get("title_is_job_title", True) else None,
                org=self.cfg.get("default_org"), published=pub,
                structured=self.cfg.get("title_is_job_title", True),
            )


def pdf_text(data: bytes, max_pages: int = 6) -> str:
    from pypdf import PdfReader
    reader = PdfReader(io.BytesIO(data))
    return "\n".join((p.extract_text() or "") for p in reader.pages[:max_pages])


class Html(Connector):
    """sources.yml example:
      - id: example_ngo
        type: html
        url: https://example.org/careers
        item: "div.job"            # one element per vacancy
        title: "h3"                # selector inside item
        link: "a"                  # selector inside item (href)
        deadline: ".deadline"      # optional
        location: ".location"      # optional
        detail: true               # fetch each vacancy page for the full text
        detail_body: "article"     # optional selector on the detail page
    """
    kind = "html"

    def fetch(self):
        base = self.cfg["url"]
        soup = BeautifulSoup(self.http.get(base).text, "lxml")
        items = soup.select(self.cfg["item"])
        if not items:
            raise RuntimeError(f"selector {self.cfg['item']!r} matched nothing (site layout may have changed)")
        seen = set(self.state.get("seen", []))
        new_seen = []
        for it in items[: int(self.cfg.get("limit", 60))]:
            t = it.select_one(self.cfg["title"]) if self.cfg.get("title") else it
            a = it.select_one(self.cfg.get("link", "a")) or (it if it.name == "a" else None)
            if not t or not a or not a.get("href"):
                continue
            link = urljoin(base, a["href"])
            new_seen.append(link)
            text = it.get_text("\n")
            if self.cfg.get("detail") and link not in seen:
                try:
                    r = self.http.get(link)
                    if link.lower().endswith(".pdf") or "pdf" in r.headers.get("content-type", ""):
                        text = pdf_text(r.content)
                    else:
                        ds = BeautifulSoup(r.text, "lxml")
                        body = ds.select_one(self.cfg["detail_body"]) if self.cfg.get("detail_body") else ds.body
                        text = (body or ds).get_text("\n")
                except Exception as e:  # keep the listing data even if the page fails
                    log.warning("detail page failed %s: %s", link, e)
            def sel(key):
                if not self.cfg.get(key):
                    return None
                n = it.select_one(self.cfg[key])
                return re.sub(r"\s+", " ", n.get_text(" ")).strip() if n else None
            from ..extract import parse_dates
            dl = sel("deadline")
            yield RawPost(
                source_id=self.cfg["id"], native_id=link, url=link, text=text,
                title=re.sub(r"\s+", " ", t.get_text(" ")).strip(),
                org=sel("org") or self.cfg.get("default_org"), location=sel("location"),
                deadline=(parse_dates(dl)[0].isoformat() if dl and parse_dates(dl) else None),
                structured=True,
            )
        self.state["seen"] = new_seen[-300:]


class Disabled(Connector):
    """Placeholder for platforms without an authorized public API (Facebook
    pages, LinkedIn Jobs). Kept in the source list so the app can show them
    once an approved integration exists; never scrapes."""
    kind = "disabled"

    def fetch(self):
        return iter(())
