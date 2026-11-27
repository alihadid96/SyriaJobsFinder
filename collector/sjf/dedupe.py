"""Duplicate detection across sources.

Confident duplicates are merged under one main listing that keeps every
original link. Uncertain matches stay separate and are flagged with
`possible_dup` so an operator can review them (overrides.yml).
"""
from collections import defaultdict
from datetime import datetime

from rapidfuzz import fuzz

from .normalize import normalize

REL_RANK = {"official": 0, "verified_channel": 1, "public_page": 2, "unverified": 3}
_STOP = {"officer", "موظف", "مسؤول", "the", "a", "an", "for", "of", "-"}


def _norm_title(t):
    return " ".join(w for w in normalize(t).split() if w not in _STOP)


def _norm_url(u):
    if not u:
        return None
    u = u.split("#")[0].split("?utm")[0].rstrip("/").lower()
    u = u.replace("https://", "").replace("http://", "").replace("www.", "")
    return u


def _days(a, b):
    try:
        da = datetime.fromisoformat((a or "")[:19])
        db = datetime.fromisoformat((b or "")[:19])
        return abs((da - db).days)
    except ValueError:
        return 999


def compare(a: dict, b: dict):
    """Return 'same', 'maybe' or None."""
    ua, ub = _norm_url(a.get("apply_url")), _norm_url(b.get("apply_url"))
    if ua and ub and ua == ub and not any(s in ua for s in ("forms.gle", "docs.google.com/forms")) or \
            (_norm_url(a.get("url")) == _norm_url(b.get("url"))):
        title_sim = fuzz.token_set_ratio(_norm_title(a["title"]), _norm_title(b["title"]))
        if title_sim >= 70:
            return "same"
    ts = fuzz.token_set_ratio(_norm_title(a["title"]), _norm_title(b["title"]))
    if ts < 85:
        return None
    oa, ob = normalize(a.get("org") or ""), normalize(b.get("org") or "")
    os_ = fuzz.token_set_ratio(oa, ob) if oa and ob else None
    same_dl = a.get("deadline") and a.get("deadline") == b.get("deadline")
    same_place = (a.get("gov") or a.get("country")) == (b.get("gov") or b.get("country"))
    if ts >= 92 and os_ is not None and os_ >= 85 and (same_dl or (not a.get("deadline") and not b.get("deadline")
                                                                     and _days(a.get("first_seen"), b.get("first_seen")) <= 7)) and same_place:
        return "same"
    if ts >= 92 and same_dl and same_place and os_ is None:
        return "maybe"
    if ts >= 88 and (os_ is None or os_ >= 75) and same_place and _days(a.get("first_seen"), b.get("first_seen")) <= 14:
        return "maybe"
    return None


def _rank(j):
    return (REL_RANK.get(j.get("reliability"), 3), 0 if j.get("source_kind") in ("reliefweb", "html", "rss") else 1,
            j.get("first_seen") or "")


def run(jobs: dict, force_same=(), force_different=()):
    """jobs: id -> job. Sets job['dup_of'], job['links'], job['possible_dup'] in place.
    Returns stats dict."""
    for j in jobs.values():
        j["dup_of"] = None
        j["links"] = []
        j["possible_dup"] = None
    different = {frozenset(p) for p in force_different}
    blocks = defaultdict(list)
    for j in jobs.values():
        words = _norm_title(j["title"]).split()
        key = words[0] if words else ""
        blocks[key].append(j)
        if len(words) > 1:
            blocks[words[-1]].append(j)
    parent = {}

    def find(x):
        while parent.get(x, x) != x:
            x = parent[x]
        return x

    def union(a, b):
        ra, rb = find(a), find(b)
        if ra != rb:
            parent[rb] = ra

    maybe = 0
    checked = set()
    for group in blocks.values():
        if len(group) > 400:
            group = sorted(group, key=lambda j: j.get("first_seen") or "", reverse=True)[:400]
        for i in range(len(group)):
            for k in range(i + 1, len(group)):
                a, b = group[i], group[k]
                if a["id"] == b["id"]:
                    continue
                pair = frozenset((a["id"], b["id"]))
                if pair in checked or pair in different:
                    continue
                checked.add(pair)
                if a["source"] == b["source"] and a.get("url") != b.get("url") and a.get("source_kind") != "telegram":
                    continue
                r = compare(a, b)
                if r == "same":
                    union(a["id"], b["id"])
                elif r == "maybe":
                    maybe += 1
                    a["possible_dup"] = a["possible_dup"] or b["id"]
                    b["possible_dup"] = b["possible_dup"] or a["id"]
    for a, b in force_same:
        if a in jobs and b in jobs:
            union(a, b)
    clusters = defaultdict(list)
    for jid in jobs:
        clusters[find(jid)].append(jobs[jid])
    merged = 0
    for members in clusters.values():
        if len(members) < 2:
            continue
        members.sort(key=_rank)
        main = members[0]
        for m in members[1:]:
            m["dup_of"] = main["id"]
            main["links"].append({"source": m["source"], "source_name": m["source_name"], "url": m["url"]})
            for f in ("deadline", "org", "apply_url", "location", "gov", "emp_type", "exp_level", "salary"):
                if not main.get(f) and m.get(f):
                    main[f] = m[f]
            merged += 1
        main["possible_dup"] = None
    return {"merged": merged, "uncertain": maybe}
