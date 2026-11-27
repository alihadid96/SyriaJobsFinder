"""Loads shared/taxonomy.json: categories, synonyms, locations, organization lists."""
import json
import os
import re
from functools import lru_cache

from .normalize import normalize, contains_term

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
TAXONOMY_PATH = os.path.join(ROOT, "shared", "taxonomy.json")


@lru_cache(maxsize=1)
def load():
    with open(TAXONOMY_PATH, encoding="utf-8") as f:
        tx = json.load(f)
    for c in tx["categories"]:
        c["_kw"] = sorted({normalize(k) for k in c["keywords"] if normalize(k)}, key=len, reverse=True)
        c["_cs"] = [re.compile(r"(?<![A-Za-z])" + re.escape(k) + r"(?![A-Za-z])") for k in c.get("case_sensitive", [])]
    for g in tx["governorates"] + tx["neighbors"]:
        g["_al"] = sorted({normalize(a) for a in g["aliases"]}, key=len, reverse=True)
    tx["_syria"] = [normalize(a) for a in tx["syria_aliases"]]
    tx["_org"] = {k: [normalize(v) for v in vals if normalize(v)] for k, vals in tx["org_lists"].items()}
    return tx


def category_ids():
    return [c["id"] for c in load()["categories"]]


def classify(title: str, body: str = "", hints=()) -> list:
    """Return category ids. Title matches are decisive; body matches only count
    when the title gave nothing (to avoid tagging every job as 'finance' just
    because the text mentions a budget)."""
    tx = load()
    nt = normalize(title)
    found = []
    for c in tx["categories"]:
        if c["id"] == "other":
            continue
        if any(contains_term(nt, k) for k in c["_kw"]) or any(p.search(title or "") for p in c["_cs"]):
            found.append(c["id"])
    if not found:
        for h in hints or ():
            cid = map_hint(h)
            if cid and cid not in found:
                found.append(cid)
    if not found and body:
        nb = normalize(body[:1500])
        scores = []
        for c in tx["categories"]:
            if c["id"] == "other":
                continue
            n = sum(1 for k in c["_kw"] if len(k) > 3 and contains_term(nb, k))
            if n >= 2:
                scores.append((n, c["id"]))
        scores.sort(reverse=True)
        found = [cid for _, cid in scores[:2]]
    return found or ["other"]


_HINT_MAP = {
    "information and communications technology": "it", "information management": "it",
    "administration/finance": "finance", "monitoring and evaluation": "meal",
    "program/project management": "project", "human resources": "hr",
    "logistics/procurement": "logistics", "advocacy/communications": "communication",
    "donor relations/grants management": "project",
}


def map_hint(h: str):
    nh = (h or "").strip().lower()
    if nh in _HINT_MAP:
        return _HINT_MAP[nh]
    n = normalize(h)
    for c in load()["categories"]:
        if n == normalize(c["en"]) or n == normalize(c["ar"]):
            return c["id"]
    return None


def locate(text: str):
    """Return (governorate_id|None, country_id, scope) where scope is
    syria | neighboring | international | remote | None."""
    tx = load()
    n = normalize(text)
    if not n:
        return None, None, None
    best = None
    for g in tx["governorates"]:
        for a in g["_al"]:
            if contains_term(n, a):
                pos = n.find(a)
                key = (pos, -len(a))          # earliest mention, longest alias wins
                if best is None or key < best[0]:
                    best = (key, g["id"])
                break
    if best:
        return best[1], "syria", "syria"
    if any(contains_term(n, a) for a in tx["_syria"]):
        return None, "syria", "syria"
    for g in tx["neighbors"]:
        if any(contains_term(n, a) for a in g["_al"]):
            return None, g["id"], "neighboring"
    return None, None, None


def org_type(org: str, hint: str = "") -> str:
    """un | ingo | local_ngo | government | private | intl_org | agency | other"""
    h = (hint or "").lower()
    tx = load()
    n = normalize(org)
    if n:
        for key in ("un", "intl_org", "ingo"):
            if any(contains_term(n, v) for v in tx["_org"][key]):
                return key
    if "red cross" in h:
        return "intl_org"
    if h.startswith("international organization"):
        return "intl_org"
    if h.startswith("government"):
        return "government"
    if n:
        if any(contains_term(n, v) for v in tx["_org"]["government"]):
            return "government"
        if any(contains_term(n, v) for v in tx["_org"]["agency"]):
            return "agency"
    if h.startswith("non-governmental"):
        if n and ("syria" in n or "سور" in n or any(contains_term(n, v) for v in tx["_org"]["local_ngo"])):
            return "local_ngo"
        return "ingo"
    if h.startswith("private") or h.startswith("other"):
        return "private" if h.startswith("private") else "other"
    if n:
        if any(contains_term(n, v) for v in tx["_org"]["local_ngo"]):
            return "local_ngo"
        if re.search(r"\b(company|co\.|ltd|llc|group|شركه|شركة|مؤسسه تجاريه)\b", n):
            return "private"
    return "other"
