import json, os, sys
from datetime import datetime, timezone, date
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import pytest
from sjf import extract, taxonomy, dedupe, status, main as M
from sjf.models import RawPost
from sjf.normalize import normalize
from sjf.connectors import base

FIX = os.path.join(os.path.dirname(__file__), "fixtures")
NOW = datetime(2026, 11, 27, 15, 0, tzinfo=timezone.utc)

def test_normalize_arabic():
    assert normalize("الإنكليزيَّة") == "الانكليزيه"
    assert normalize("٢٥-١٢-٢٠٢٦") == "25-12-2026"

def test_dates():
    assert extract.find_deadline("آخر يوم للتقديم للشاغر: 25-12-2026") == date(2026, 12, 25)
    assert extract.find_deadline("Deadline: 30 Apr 2027") == date(2027, 4, 30)
    assert extract.find_deadline("Closing date: April 3, 2027") == date(2027, 4, 3)
    assert extract.find_deadline("آخر موعد للتقديم 5 كانون الثاني 2027") == date(2027, 1, 5)
    assert extract.find_deadline("الموعد النهائي: ٢٠٢٦/١٢/٠٧") == date(2026, 12, 7)
    assert extract.find_deadline("no date here") is None

def test_classify():
    assert "meal" in taxonomy.classify("Accountability Officer")
    assert "finance" in taxonomy.classify("محاسب")
    assert "it" in taxonomy.classify("IT Assistant")
    assert "it" not in taxonomy.classify("Is it worth it")
    assert set(taxonomy.classify("Information Management Officer")) >= {"it", "meal"}
    assert taxonomy.classify("Something odd") == ["other"]

def test_locate_and_org():
    assert taxonomy.locate("سوريا - الباب")[0] == "aleppo"
    assert taxonomy.locate("Gaziantep, Turkey")[2] == "neighboring"
    assert taxonomy.locate("ريف دمشق - جرمانا")[0] == "rural_damascus"
    assert taxonomy.org_type("UNICEF") == "un"
    assert taxonomy.org_type("Norwegian Refugee Council") == "ingo"
    assert taxonomy.org_type("منظمة الروَّاد للتعاون والتنمية") == "local_ngo"

def test_experience_languages():
    assert extract.find_experience("Minimum 2 years of experience in procurement") == ("1-3", 2)
    assert extract.find_experience("خبرة لا تقل عن 3 سنوات") == ("3-5", 3)
    assert extract.find_experience("حديث التخرج مقبول")[0] == "fresh"
    assert extract.find_languages("Fluent English and Arabic") == ["ar", "en"]

class FakeHttp(base.Http):
    def get(self, url, check_robots=True, **kw):
        class R: pass
        r = R()
        name = "telegram.html" if "t.me" in url else "reliefweb.xml"
        if "before=" in url:
            r.text = "<html></html>"; r.content = b""
            return r
        data = open(os.path.join(FIX, name), "rb").read()
        r.content = data; r.text = data.decode(); r.headers = {}
        return r

def test_full_pipeline(tmp_path, monkeypatch):
    monkeypatch.setattr(M, "Http", lambda delay=1.5: FakeHttp())
    monkeypatch.delenv("RELIEFWEB_APPNAME", raising=False)
    class FixedDT(datetime):
        @classmethod
        def now(cls, tz=None): return NOW
    monkeypatch.setattr(M, "datetime", FixedDT)
    out = tmp_path / "out"
    rc = M.main(["--out", str(out), "--force"])
    assert rc == 0
    feed = json.load(open(out / "jobs.json"))
    jobs = {j["title"]: j for j in feed["jobs"]}
    print(json.dumps(feed["jobs"], ensure_ascii=False, indent=1))
    # greeting post is not a job
    assert not any("السلام" in t for t in jobs)
    edu = jobs["منسق/ة برنامج التعليم"]
    assert edu["deadline"] == "2026-12-25" and edu["gov"] == "aleppo" and "education" in edu["cats"]
    assert edu["exp_level"] == "3-5" and "en" in edu["langs"]
    acc = next(j for t, j in jobs.items() if "محاسب" in t)
    assert "finance" in acc["cats"] and acc["gov"] == "damascus" and acc["emp_type"] == "full_time"
    assert acc["exp_level"] == "fresh" and acc.get("salary")
    dev = next(j for t, j in jobs.items() if "Odoo" in t)
    assert dev["work_mode"] == "remote" and "it" in dev["cats"]
    # World Vision posted on Telegram and ReliefWeb -> one listing, official source wins, both links kept
    wv = [j for j in feed["jobs"] if "Supply Chain" in j["title"]]
    assert len(wv) == 1 and wv[0]["source"] == "reliefweb"
    assert any(l["source"] == "tg_jobs_syria_turkey" for l in wv[0]["links"])
    assert jobs["MEAL Officer"]["org_type"] == "ingo" and jobs["MEAL Officer"]["status"] == "new"
    assert jobs["Finance Assistant"]["status"] == "expired"
    det = json.load(open(out / "d" / (wv[0]["id"] + ".json")))
    assert "procurement" in det["responsibilities"].lower()
    meta = json.load(open(out / "meta.json"))
    assert any(s["id"] == "linkedin_jobs" and not s["enabled"] for s in meta["sources"])
    # second run reuses state: nothing duplicated
    rc = M.main(["--out", str(out), "--state", str(out / "state.json"), "--force"])
    feed2 = json.load(open(out / "jobs.json"))
    assert len(feed2["jobs"]) == len(feed["jobs"])

def test_status():
    today = NOW.date()
    assert status.compute({"deadline": "2026-11-27"}, today, NOW) == "closing_today"
    assert status.compute({"deadline": "2026-11-29", "first_seen": "2026-11-01T00:00:00+00:00"}, today, NOW) == "closing_soon"
    assert status.compute({"first_seen": "2026-11-01T00:00:00+00:00"}, today, NOW) == "deadline_unknown"
    assert status.compute({"first_seen": "2026-11-01T00:00:00+00:00", "source_unavailable": True}, today, NOW) == "source_unavailable"

def test_llm_verify_never_invents():
    from sjf.enrich import verify
    text = "Job title: Nurse\nDeadline: 10/12/2026"
    v = verify({"title": "Nurse", "organization": "WHO", "deadline": "2026-12-10", "experience_years": 5}, text)
    assert v == {"title": "Nurse", "deadline": "2026-12-10"}

def test_jobsy_parsing():
    from sjf.connectors.jobsy import parse_list, parse_view, JobSy
    rows = parse_list(open(os.path.join(FIX, "jobsy", "list.html"), encoding="utf-8").read())
    assert len(rows) >= 10 and rows[0]["id"].isdigit() and rows[0]["title"] and rows[0]["org"]
    v = parse_view(open(os.path.join(FIX, "jobsy", "view.html"), encoding="utf-8").read())
    assert v["job title"] == "Crafts Production Officer" and v["expiry date"] == "Dec 07, 2026"
    assert v["to work for"] == "Turquoise Mountain" and v["city"] == "Damascus"

    class H(base.Http):
        def get(self, url, check_robots=True, **kw):
            class R: pass
            r = R(); r.headers = {}
            if "forCity" in url:
                name = "list.html" if "id=1" in url and "page" not in url else None
                r.text = open(os.path.join(FIX, "jobsy", name), encoding="utf-8").read() if name else "<html></html>"
            elif "view.php" in url:
                r.text = open(os.path.join(FIX, "jobsy", "view.html"), encoding="utf-8").read()
            else:
                r.content = open(os.path.join(FIX, "jobsy", "req.pdf"), "rb").read()
            return r
    st = {}
    posts = list(JobSy({"id": "job_sy", "details_per_run": 3}, H(), st).fetch())
    assert len(posts) == 3
    job, det = extract.extract(posts[0], {"id": "job_sy", "name": "Job.sy", "type": "jobsy"}, NOW)
    assert job["deadline"] == "2026-12-07" and job["gov"] == "damascus" and job["org"] == "Turquoise Mountain"
    assert job["emp_type"] == "full_time"
    assert len(st["seen"]) == 3      # unfetched new vacancies are retried next run
