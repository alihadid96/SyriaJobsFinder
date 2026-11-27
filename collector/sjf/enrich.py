"""Optional enrichment: OCR for image-only posts and LLM extraction.

Both are off unless configured:
  - OCR needs the `tesseract` binary (installed by the collect workflow) and
    `ocr: true` on the source.
  - LLM extraction needs the ANTHROPIC_API_KEY secret. The model only fills
    fields; any value it returns that cannot be found in the original text is
    discarded, so the model cannot invent a title, organization or deadline.
"""
import json
import os
import shutil
import subprocess
import tempfile

from .connectors.base import log
from .normalize import normalize


def ocr_available() -> bool:
    return shutil.which("tesseract") is not None


def ocr_images(http, urls, limit=2) -> str:
    if not ocr_available():
        return ""
    out = []
    for u in urls[:limit]:
        try:
            data = http.get(u, check_robots=False).content
            with tempfile.NamedTemporaryFile(suffix=".jpg", delete=False) as f:
                f.write(data)
                path = f.name
            res = subprocess.run(["tesseract", path, "-", "-l", "ara+eng", "--psm", "6"],
                                 capture_output=True, text=True, timeout=60)
            os.unlink(path)
            if res.stdout.strip():
                out.append(res.stdout)
        except Exception as e:
            log.warning("ocr failed for %s: %s", u, e)
    return "\n".join(out)


LLM_FIELDS = ["title", "organization", "location", "deadline", "employment_type", "experience_years",
              "languages", "salary", "skills"]

PROMPT = """You extract job-advertisement fields. The ad may be Arabic, English or mixed.
Return ONLY a JSON object with these keys: title, organization, location, deadline (YYYY-MM-DD),
employment_type (full_time|part_time|temporary|contract|consultancy|internship|volunteer),
experience_years (integer), languages (list of ISO codes), salary, skills (list, max 8, copied from the ad).
Use null for anything the ad does not state explicitly. Never guess, never translate names,
copy title and organization exactly as written. If the text is not a job vacancy, return {"not_job": true}.

Advertisement:
<<<
%s
>>>"""


class Llm:
    def __init__(self, budget: int = 40):
        self.key = os.environ.get("ANTHROPIC_API_KEY")
        self.model = os.environ.get("SJF_LLM_MODEL", "claude-haiku-5-5")
        self.budget = int(os.environ.get("SJF_LLM_BUDGET", budget))
        self.used = 0

    @property
    def enabled(self):
        return bool(self.key) and self.used < self.budget

    def extract(self, http, text: str):
        if not self.enabled:
            return None
        self.used += 1
        try:
            r = http.post("https://api.anthropic.com/v1/messages", headers={
                "x-api-key": self.key, "anthropic-version": "2023-06-01", "content-type": "application/json",
            }, json={"model": self.model, "max_tokens": 600,
                     "messages": [{"role": "user", "content": PROMPT % text[:6000]}]})
            content = "".join(b.get("text", "") for b in r.json().get("content", []))
            start, end = content.find("{"), content.rfind("}")
            data = json.loads(content[start:end + 1])
        except Exception as e:
            log.warning("llm extraction failed: %s", e)
            return None
        if data.get("not_job"):
            return {"not_job": True}
        return verify(data, text)


def verify(data: dict, text: str) -> dict:
    """Drop any text value that does not literally occur in the source text."""
    nt = normalize(text)
    out = {}
    for k in ("title", "organization", "location", "salary"):
        v = data.get(k)
        if isinstance(v, str) and v.strip() and normalize(v) and normalize(v) in nt:
            out[k] = v.strip()
    dl = data.get("deadline")
    if isinstance(dl, str) and len(dl) == 10:
        from .extract import parse_dates
        if dl in {d.isoformat() for d in parse_dates(text)}:
            out["deadline"] = dl
    et = data.get("employment_type")
    if et in ("full_time", "part_time", "temporary", "contract", "consultancy", "internship", "volunteer"):
        out["employment_type"] = et
    ey = data.get("experience_years")
    if isinstance(ey, int) and 0 <= ey <= 40 and str(ey) in text:
        out["experience_years"] = ey
    skills = [s for s in (data.get("skills") or []) if isinstance(s, str) and normalize(s) and normalize(s) in nt]
    if skills:
        out["skills"] = skills[:8]
    return out
