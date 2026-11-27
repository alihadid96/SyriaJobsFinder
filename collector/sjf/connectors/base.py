import logging
import time
import urllib.robotparser
from urllib.parse import urlparse

import requests

log = logging.getLogger("sjf")

USER_AGENT = "SyriaJobsFinderBot/1.0 (+https://github.com/alihadid96/SyriaJobsFinder; job-search aggregator, respects robots.txt)"


class Http:
    """Polite HTTP client: one session, fixed user agent, per-host delay,
    robots.txt checks, and no retries that would hammer a source."""

    def __init__(self, delay: float = 1.5, timeout: int = 25):
        self.s = requests.Session()
        self.s.headers.update({"User-Agent": USER_AGENT, "Accept-Language": "ar,en;q=0.8"})
        self.delay = delay
        self.timeout = timeout
        self._last = {}
        self._robots = {}

    def allowed(self, url: str) -> bool:
        p = urlparse(url)
        base = f"{p.scheme}://{p.netloc}"
        rp = self._robots.get(base)
        if rp is None:
            rp = urllib.robotparser.RobotFileParser()
            try:
                r = self.s.get(base + "/robots.txt", timeout=self.timeout)
                rp.parse(r.text.splitlines() if r.status_code == 200 else [])
            except requests.RequestException:
                rp.parse([])
            self._robots[base] = rp
        return rp.can_fetch(USER_AGENT, url)

    def get(self, url: str, check_robots: bool = True, **kw) -> requests.Response:
        if check_robots and not self.allowed(url):
            raise PermissionError(f"robots.txt disallows {url}")
        host = urlparse(url).netloc
        wait = self.delay - (time.time() - self._last.get(host, 0))
        if wait > 0:
            time.sleep(wait)
        try:
            r = self.s.get(url, timeout=self.timeout, **kw)
        finally:
            self._last[host] = time.time()
        if r.status_code == 429:
            raise RuntimeError(f"rate limited by {host}; will try again next run")
        r.raise_for_status()
        return r

    def post(self, url: str, **kw) -> requests.Response:
        r = self.s.post(url, timeout=self.timeout, **kw)
        r.raise_for_status()
        return r


class Connector:
    """A connector yields RawPost objects for one configured source."""
    kind = "base"

    def __init__(self, cfg: dict, http: Http, state: dict):
        self.cfg = cfg
        self.http = http
        self.state = state          # per-source persistent dict (e.g. last seen post id)

    def fetch(self):
        raise NotImplementedError
