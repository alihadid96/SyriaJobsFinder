"""Public Telegram channels, read through Telegram's own public web preview
(https://t.me/s/<channel>). This works only for public channels that have the
preview enabled; private groups and channels are never accessed.

Text and photos are collected. Image-only posts are read with OCR when the
source sets `ocr: true` and tesseract is installed.
"""
import re

from bs4 import BeautifulSoup

from ..models import RawPost
from .base import Connector, log


def _post_text(node) -> str:
    if node is None:
        return ""
    for br in node.find_all("br"):
        br.replace_with("\n")
    # keep link targets for shortened/hidden links
    for a in node.find_all("a"):
        href = a.get("href", "")
        if href.startswith("http") and href not in a.get_text():
            a.append(f" {href}")
    return node.get_text()


class Telegram(Connector):
    kind = "telegram"

    def fetch(self):
        ch = self.cfg["channel"].lstrip("@").split("/")[-1]
        last_seen = int(self.state.get("last_post", 0))
        # first run (or after a reset) reads further back to fill the list
        pages = int(self.cfg.get("pages", 2)) if last_seen else int(self.cfg.get("initial_pages", 6))
        before = None
        newest = last_seen
        for _ in range(pages):
            url = f"https://t.me/s/{ch}" + (f"?before={before}" if before else "")
            html = self.http.get(url, check_robots=False).text
            soup = BeautifulSoup(html, "lxml")
            msgs = soup.select("div.tgme_widget_message[data-post]")
            if not msgs:
                if before is None:
                    raise RuntimeError(f"no public preview for @{ch} (private, renamed or preview disabled)")
                break
            ids = []
            for m in msgs:
                post = m.get("data-post", "")
                try:
                    pid = int(post.split("/")[-1])
                except ValueError:
                    continue
                ids.append(pid)
                if pid <= last_seen and self.cfg.get("incremental", True):
                    continue
                newest = max(newest, pid)
                text = _post_text(m.select_one(".tgme_widget_message_text"))
                tm = m.select_one(".tgme_widget_message_date time")
                fwd = m.select_one(".tgme_widget_message_forwarded_from_name")
                imgs = []
                for ph in m.select(".tgme_widget_message_photo_wrap"):
                    mm = re.search(r"url\(['\"]?(.*?)['\"]?\)", ph.get("style", ""))
                    if mm:
                        imgs.append(mm.group(1))
                if not text.strip() and not imgs:
                    continue
                yield RawPost(
                    source_id=self.cfg["id"], native_id=str(pid),
                    url=f"https://t.me/{post}", text=text,
                    published=tm.get("datetime") if tm else None,
                    image_urls=imgs, forwarded_from=fwd.get_text(strip=True) if fwd else None,
                )
            if not ids or min(ids) <= last_seen:
                break
            before = min(ids)
        self.state["last_post"] = newest
        log.info("telegram @%s: newest post %s", ch, newest)
