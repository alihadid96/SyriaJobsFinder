"""SyriaJobs Finder collection engine.

    python -m sjf.main --state data/state.json --out data/ [--force] [--only SOURCE_ID]

Reads sources.yml and overrides.yml, runs every enabled source that is due,
extracts and classifies new posts, removes duplicates, computes status and
writes the public feed:

    out/meta.json      sources, counts, generation time
    out/jobs.json      all listings (lightweight cards)
    out/d/<id>.json    full details of each listing
    out/stats.json     admin analytics
    out/state.json     collector memory (seen posts, per-source state)
"""
import argparse
import json
import logging
import os
import sys
import time
import traceback
from collections import Counter
from datetime import datetime, timedelta, timezone

import yaml

from . import dedupe, extract, status, taxonomy
from .connectors import REGISTRY
from .connectors.base import Http, log
from .enrich import Llm, ocr_images

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SCHEMA = 1
EXTRACTOR_VERSION = 2   # bump to re-extract everything with improved rules
KEEP_EXPIRED_DAYS = 21
KEEP_UNDATED_DAYS = 45
MAX_FAILS_BEFORE_UNAVAILABLE = 3


def load_yaml(path, default):
    if not os.path.exists(path):
        return default
    with open(path, encoding="utf-8") as f:
        return yaml.safe_load(f) or default


def load_state(path):
    if path and os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            st = json.load(f)
        if st.get("schema") == SCHEMA:
            return st
    return {"schema": SCHEMA, "jobs": {}, "details": {}, "sources": {}, "runs": []}


def due(src, sstate, now, force):
    if force:
        return True
    last = sstate.get("last_run")
    if not last:
        return True
    interval = int(src.get("interval_minutes", 30))
    return now - datetime.fromisoformat(last) >= timedelta(minutes=interval) - timedelta(minutes=2)


def collect_source(src, sstate, http, llm, now, jobs, details, first_seen=None):
    first_seen = first_seen or {}
    cls = REGISTRY.get(src["type"])
    if cls is None:
        raise ValueError(f"unknown source type {src['type']}")
    conn = cls(src, http, sstate.setdefault("conn", {}))
    new = updated = skipped = 0
    for raw in conn.fetch():
        jid = extract.job_id(raw.source_id, raw.native_id)
        if not raw.text.strip() and raw.image_urls and src.get("ocr"):
            raw.text = ocr_images(http, raw.image_urls)
        elif raw.image_urls and src.get("ocr") and len(raw.text) < 80:
            raw.text += "\n" + ocr_images(http, raw.image_urls)
        res = extract.extract(raw, src, now)
        if res is None:
            skipped += 1
            continue
        job, det = res
        if not raw.structured and llm.enabled and jid not in jobs:
            got = llm.extract(http, raw.text)
            if got and got.get("not_job"):
                skipped += 1
                continue
            if got:
                job["title"] = got.get("title") or job["title"]
                job["org"] = job["org"] or got.get("organization")
                job["deadline"] = job["deadline"] or got.get("deadline")
                job["emp_type"] = job["emp_type"] or got.get("employment_type")
                job["salary"] = job["salary"] or got.get("salary")
                det["skills"] = got.get("skills", [])
                if got.get("experience_years") is not None and not job["exp_years"]:
                    job["exp_years"] = got["experience_years"]
                    job["exp_level"] = extract._level(got["experience_years"])
                job["org_type"] = taxonomy.org_type(job["org"] or "", src.get("org_type_hint", ""))
                job["cats"] = taxonomy.classify(job["title"], raw.text)
                job["ai"] = True
        old = jobs.get(jid)
        if old:
            job["first_seen"] = old.get("first_seen", job["first_seen"])
            updated += 1
        else:
            job["first_seen"] = first_seen.get(jid) or job["first_seen"]
            new += 1
        jobs[jid] = job
        details[jid] = det
    return new, updated, skipped


def prune(jobs, details, today):
    drop = []
    for jid, j in jobs.items():
        dl = j.get("deadline")
        try:
            if dl and (today - datetime.fromisoformat(dl[:10]).date()).days > KEEP_EXPIRED_DAYS:
                drop.append(jid)
                continue
            if not dl:
                seen = datetime.fromisoformat((j.get("published") or j["first_seen"]).replace("Z", "+00:00")).date()
                if (today - seen).days > KEEP_UNDATED_DAYS:
                    drop.append(jid)
        except ValueError:
            continue
    for jid in drop:
        jobs.pop(jid, None)
        details.pop(jid, None)
    return len(drop)


def apply_overrides(jobs, ov):
    for jid, patch in (ov.get("jobs") or {}).items():
        if jid in jobs and isinstance(patch, dict):
            jobs[jid].update({k: v for k, v in patch.items() if k != "hide"})
            if patch.get("hide"):
                jobs[jid]["hidden"] = True


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--sources", default=os.path.join(HERE, "sources.yml"))
    ap.add_argument("--overrides", default=os.path.join(HERE, "overrides.yml"))
    ap.add_argument("--state", default=None)
    ap.add_argument("--out", required=True)
    ap.add_argument("--force", action="store_true")
    ap.add_argument("--only", default=None)
    a = ap.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")

    now = datetime.now(timezone.utc).replace(microsecond=0)
    today = now.date()
    cfg = load_yaml(a.sources, {"sources": []})
    ov = load_yaml(a.overrides, {})
    st = load_state(a.state)
    if st.get("extractor") != EXTRACTOR_VERSION:
        # re-collect with the new rules but keep when each job was first discovered
        st["first_seen"] = {jid: j.get("first_seen") for jid, j in st["jobs"].items()} | st.get("first_seen", {})
        st["jobs"], st["details"] = {}, {}
        for s_ in st["sources"].values():
            s_.pop("conn", None)
            s_.pop("last_run", None)
        st["extractor"] = EXTRACTOR_VERSION
    jobs, details = st["jobs"], st["details"]
    http = Http(delay=float(cfg.get("request_delay_seconds", 1.5)))
    llm = Llm(budget=int(cfg.get("llm_budget_per_run", 40)))

    run = {"at": now.isoformat(), "sources": {}}
    for src in cfg.get("sources", []):
        sid = src["id"]
        sstate = st["sources"].setdefault(sid, {})
        if not src.get("enabled", True) or src["type"] in ("facebook", "linkedin"):
            continue
        if a.only and sid != a.only:
            continue
        if not due(src, sstate, now, a.force):
            continue
        t0 = time.time()
        try:
            n, u, s = collect_source(src, sstate, http, llm, now, jobs, details, st.get("first_seen"))
            sstate.update(last_ok=now.isoformat(), fails=0, last_error=None)
            run["sources"][sid] = {"ok": True, "new": n, "updated": u, "skipped": s, "secs": round(time.time() - t0, 1)}
            log.info("%s: %d new, %d updated, %d not jobs", sid, n, u, s)
        except Exception as e:
            sstate["fails"] = int(sstate.get("fails", 0)) + 1
            sstate["last_error"] = f"{type(e).__name__}: {e}"[:300]
            run["sources"][sid] = {"ok": False, "error": sstate["last_error"]}
            log.error("%s failed: %s", sid, e)
            log.debug(traceback.format_exc())
        sstate["last_run"] = now.isoformat()

    pruned = prune(jobs, details, today)
    if st.get("first_seen"):
        st["first_seen"] = {k: v for k, v in st["first_seen"].items() if k in jobs}
    unavailable = {sid for sid, s in st["sources"].items() if int(s.get("fails", 0)) >= MAX_FAILS_BEFORE_UNAVAILABLE}
    for j in jobs.values():
        j["source_unavailable"] = j["source"] in unavailable or None
        j.pop("hidden", None)
    apply_overrides(jobs, ov)
    dstats = dedupe.run(jobs, force_same=ov.get("same", []) or [], force_different=ov.get("different", []) or [])
    for j in jobs.values():
        j["status"] = status.compute(j, today, now)
    run.update(pruned=pruned, **dstats)
    st["runs"] = (st.get("runs", []) + [run])[-200:]
    publish(a.out, st, cfg, now)
    write_summary(st, cfg, run)
    return 0


def _clean(j):
    return {k: v for k, v in j.items() if v not in (None, [], "") and k not in ("dup_of", "hidden")}


def publish(out, st, cfg, now):
    os.makedirs(os.path.join(out, "d"), exist_ok=True)
    jobs, details = st["jobs"], st["details"]
    visible = [j for j in jobs.values() if not j.get("dup_of") and not j.get("hidden")]
    visible.sort(key=lambda j: (j.get("published") or j["first_seen"]), reverse=True)
    cards = [_clean(j) for j in visible]
    sources_meta = []
    counts = Counter(j["source"] for j in visible)
    for src in cfg.get("sources", []):
        s = st["sources"].get(src["id"], {})
        sources_meta.append({
            "id": src["id"], "name": src.get("name", src["id"]), "type": src["type"],
            "reliability": src.get("reliability", "unverified"), "url": src.get("public_url") or src.get("url"),
            "enabled": bool(src.get("enabled", True)) and src["type"] not in ("facebook", "linkedin"),
            "note": src.get("note"), "count": counts.get(src["id"], 0),
            "last_ok": s.get("last_ok"), "ok": not s.get("fails"),
        })
    meta = {"schema": SCHEMA, "generated_at": now.isoformat(), "count": len(cards), "sources": sources_meta,
            "taxonomy_version": taxonomy.load()["version"]}
    _dump(os.path.join(out, "jobs.json"), {"schema": SCHEMA, "generated_at": now.isoformat(), "jobs": cards})
    _dump(os.path.join(out, "meta.json"), meta)
    keep = set()
    for j in visible:
        d = details.get(j["id"])
        if d:
            _dump(os.path.join(out, "d", j["id"] + ".json"), _clean(d) | {"id": j["id"]})
            keep.add(j["id"] + ".json")
    for f in os.listdir(os.path.join(out, "d")):
        if f not in keep:
            os.remove(os.path.join(out, "d", f))
    _dump(os.path.join(out, "stats.json"), stats(st, visible, now))
    _dump(os.path.join(out, "state.json"), st, pretty=False)


def stats(st, visible, now):
    today = now.date().isoformat()
    runs = st.get("runs", [])[-96:]
    attempts = sum(len(r["sources"]) for r in runs)
    oks = sum(1 for r in runs for s in r["sources"].values() if s.get("ok"))
    total = len(st["jobs"])
    dups = sum(1 for j in st["jobs"].values() if j.get("dup_of"))
    return {
        "generated_at": now.isoformat(),
        "total_listings": len(visible),
        "total_records": total,
        "collected_today": sum(1 for j in st["jobs"].values() if (j.get("first_seen") or "").startswith(today)),
        "by_category": Counter(c for j in visible for c in j["cats"]).most_common(),
        "by_source": Counter(j["source"] for j in visible).most_common(),
        "by_governorate": Counter(j.get("gov") or j.get("scope") or "unknown" for j in visible).most_common(),
        "by_status": Counter(j["status"] for j in visible).most_common(),
        "active": sum(1 for j in visible if j["status"] != "expired"),
        "expired": sum(1 for j in visible if j["status"] == "expired"),
        "duplicate_rate": round(dups / total, 3) if total else 0,
        "uncertain_duplicates": sum(1 for j in visible if j.get("possible_dup")),
        "collection_success_rate": round(oks / attempts, 3) if attempts else None,
        "source_errors": {sid: s.get("last_error") for sid, s in st["sources"].items() if s.get("last_error")},
    }


def write_summary(st, cfg, run):
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if not path:
        return
    visible = [j for j in st["jobs"].values() if not j.get("dup_of")]
    s = stats(st, visible, datetime.fromisoformat(run["at"]))
    lines = ["## SyriaJobs Finder collection", "",
             f"**Listings:** {s['total_listings']} · **Active:** {s['active']} · **Collected today:** {s['collected_today']} · "
             f"**Duplicates merged:** {run.get('merged', 0)} · **Uncertain:** {run.get('uncertain', 0)} · "
             f"**Success rate (24h):** {s['collection_success_rate']}", "",
             "| Source | Result | New | Updated | Not jobs |", "|---|---|---|---|---|"]
    for sid, r in run["sources"].items():
        lines.append(f"| {sid} | {'✅' if r.get('ok') else '❌ ' + r.get('error', '')} | {r.get('new', '')} | {r.get('updated', '')} | {r.get('skipped', '')} |")
    lines += ["", "| Category | Jobs |", "|---|---|"] + [f"| {c} | {n} |" for c, n in s["by_category"]]
    with open(path, "a", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


def _dump(path, obj, pretty=False):
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, separators=(",", ":"), indent=None)


if __name__ == "__main__":
    sys.exit(main())
