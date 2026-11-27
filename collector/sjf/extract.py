"""Rule-based extraction of job fields from Arabic / English / mixed text.

Principle: never invent. Every value returned is either taken from a structured
source field or matched literally in the advertisement text. When nothing is
found the value stays None (shown as "Not specified" in the app).
"""
import hashlib
import re
from datetime import date, datetime, timezone

from . import taxonomy
from .models import RawPost
from .normalize import normalize, fix_digits, clean_spaces, contains_term

# ---------------------------------------------------------------- dates
_EN_MONTHS = {m: i for i, m in enumerate(
    ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"], 1)}
_AR_MONTHS = {
    "كانون الثاني": 1, "يناير": 1, "شباط": 2, "فبراير": 2, "اذار": 3, "مارس": 3, "نيسان": 4, "ابريل": 4,
    "ايار": 5, "مايو": 5, "حزيران": 6, "يونيو": 6, "تموز": 7, "يوليو": 7, "اب": 8, "اغسطس": 8,
    "ايلول": 9, "سبتمبر": 9, "تشرين الاول": 10, "اكتوبر": 10, "تشرين الثاني": 11, "نوفمبر": 11,
    "كانون الاول": 12, "ديسمبر": 12,
}
_AR_MONTH_RE = "|".join(sorted(map(re.escape, _AR_MONTHS), key=len, reverse=True))

_D_NUM = re.compile(r"(?<!\d)(\d{1,2})\s*[/.\-]\s*(\d{1,2})\s*[/.\-]\s*(\d{4}|\d{2})(?!\d)")
_D_ISO = re.compile(r"(?<!\d)(\d{4})\s*[/.\-]\s*(\d{1,2})\s*[/.\-]\s*(\d{1,2})(?!\d)")
_D_EN1 = re.compile(r"(?<!\d)(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?([a-z]{3,9})\.?,?\s+(\d{4})", re.I)
_D_EN2 = re.compile(r"([a-z]{3,9})\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})", re.I)
_D_AR = re.compile(r"(?<!\d)(\d{1,2})\s*(?:من\s*)?(?:شهر\s*)?(" + _AR_MONTH_RE + r")\s*(?:\(\s*\d{1,2}\s*\)\s*)?(?:لعام|عام|سنه)?\s*(\d{4})")
_D_NOYEAR = re.compile(r"(?<!\d)(\d{1,2})\s*[/.\-]\s*(\d{1,2})(?![\d/.\-])")


def _mk(y, m, d):
    try:
        y = int(y)
        if y < 100:
            y += 2000
        return date(y, int(m), int(d))
    except ValueError:
        return None


def parse_dates(text: str, ref: date = None):
    """Find all dates in text, in order of appearance. Numeric dates are day-first
    (the convention in Syria) unless that is impossible."""
    if not text:
        return []
    t = normalize(fix_digits(text)).replace("،", " ")
    raw = fix_digits(text)
    found = []
    for m in _D_ISO.finditer(raw):
        d = _mk(m.group(1), m.group(2), m.group(3))
        if d:
            found.append((m.start(), d))
    for m in _D_NUM.finditer(raw):
        a, b, y = int(m.group(1)), int(m.group(2)), m.group(3)
        d = _mk(y, b, a) if b <= 12 else _mk(y, a, b)
        if d:
            found.append((m.start(), d))
    for m in _D_EN1.finditer(raw):
        mon = _EN_MONTHS.get(m.group(2)[:3].lower())
        if mon:
            d = _mk(m.group(3), mon, m.group(1))
            if d:
                found.append((m.start(), d))
    for m in _D_EN2.finditer(raw):
        mon = _EN_MONTHS.get(m.group(1)[:3].lower())
        if mon:
            d = _mk(m.group(3), mon, m.group(2))
            if d:
                found.append((m.start(), d))
    for m in _D_AR.finditer(t):
        mon = _AR_MONTHS.get(m.group(2))
        d = _mk(m.group(3), mon, m.group(1))
        if d:
            found.append((m.start() + 10_000, d))   # positions in a different string; keep after
    found.sort(key=lambda x: x[0])
    out = []
    for _, d in found:
        if d not in out and 2000 <= d.year <= 2100:
            out.append(d)
    if not out and ref:
        m = _D_NOYEAR.search(raw)
        if m:
            a, b = int(m.group(1)), int(m.group(2))
            if 1 <= b <= 12 and 1 <= a <= 31:
                d = _mk(ref.year, b, a)
                if d and (d - ref).days < -60:
                    d = _mk(ref.year + 1, b, a)
                if d:
                    out.append(d)
    return out


_DEADLINE_LABELS = [
    r"deadline", r"closing date", r"close date", r"closes on", r"closing on", r"apply by", r"apply before",
    r"last date", r"last day", r"applications? close", r"application deadline", r"due date", r"end date",
    r"اخر موعد", r"آخر موعد", r"اخر يوم", r"آخر يوم", r"تاريخ الاغلاق", r"تاريخ الإغلاق", r"الموعد النهائي",
    r"موعد الاغلاق", r"ينتهي التقديم", r"اخر تاريخ", r"آخر تاريخ", r"لغايه", r"لغاية", r"حتى تاريخ",
]
_DEADLINE_RE = re.compile(r"(" + "|".join(_DEADLINE_LABELS) + r")[^\n]{0,80}", re.I)


def find_deadline(text: str, ref: date = None):
    if not text:
        return None
    for m in _DEADLINE_RE.finditer(fix_digits(text)):
        seg = m.group(0)
        ds = parse_dates(seg, ref)
        if ds:
            return ds[0]
    # Arabic text after normalization (handles letter variants in the label)
    nt = normalize(text)
    for lab in ("اخر موعد", "اخر يوم", "تاريخ الاغلاق", "الموعد النهائي", "موعد الاغلاق", "اخر تاريخ"):
        i = nt.find(lab)
        if i >= 0:
            ds = parse_dates(nt[i:i + 80], ref)
            if ds:
                return ds[0]
    return None


# ---------------------------------------------------------------- fields
_LABEL_TITLE = re.compile(
    r"^\s*[#*•\-]*\s*(?:job\s*title|position\s*title|position|vacancy|title|role|jop\s*title|job"
    r"|المسمى الوظيفي|المسمي الوظيفي|المنصب الوظيفي|الشاغر الوظيفي|اسم الشاغر|عنوان الشاغر|المسمى|اسم الوظيفه|اسم الوظيفة|عنوان الوظيفه|عنوان الوظيفة|الوظيفه|الوظيفة|الشاغر|المنصب)"
    r"\s*[:：\-–]\s*(.{3,120})$", re.I | re.M)
_LABEL_ORG = re.compile(
    r"^\s*[#*•\-]*\s*(?:organi[sz]ation|organi[sz]ation name|company|employer|agency|ngo|hiring organi[sz]ation"
    r"|المنظمه|المنظمة|اسم المنظمه|اسم المنظمة|اسم الجهه|اسم الجهة|الجهه|الجهة|الشركه|الشركة|الجمعيه|الجمعية|المؤسسه|المؤسسة)"
    r"\s*[:：\-–]\s*(.{2,100})$", re.I | re.M)
_LABEL_LOC = re.compile(
    r"^\s*[#*•\-]*\s*(?:location|duty station|work location|place of work|based in|city"
    r"|مكان العمل|موقع العمل|المكان|الموقع|المدينه|المدينة|مقر العمل)\s*[:：\-–]\s*(.{2,100})$", re.I | re.M)
_LOOKING_FOR = re.compile(
    r"^(.{2,80}?)\s+(?:is|are)\s+(?:looking for|hiring|seeking|recruiting|inviting applications for)\s+(?:an?\s+|the\s+)?"
    r"[\"“']?(.{3,100}?)[\"”']?(?:\s+(?:in|for|based|to|at)\b.*)?$", re.I | re.M)
_AR_ORG_HASHTAG = re.compile(r"#((?:منظمه|منظمة|جمعيه|جمعية|مؤسسه|مؤسسة|شركه|شركة)[_\w]{2,60})")
_AR_ANNOUNCE = re.compile(r"^\s*(?:تعلن|يعلن|تعلم)\s+(.{3,80}?)\s+عن\s+(?:حاجتها|حاجته|رغبتها|توفر|وجود|فتح باب)", re.M)
_WANTED = re.compile(r"^\s*(?:مطلوب|نبحث عن|بحاجه الى|بحاجة إلى|بحاجة الى|فرصة عمل|فرصه عمل)\s*[:：\-–]?\s*(.{3,80})$", re.M)
_AR_ORG_INLINE = re.compile(r"((?:منظمة|منظمه|جمعية|جمعيه|مؤسسة|مؤسسه|هيئة|هيئه)\s+[^\n،,.:#\d]{3,50}?)(?:\s+(?:عن|في|ب|ل)\s|[\n،,.:]|$)")
URL_RE = re.compile(r"https?://[^\s<>\"'\)\]]+")

_JOB_SIGNALS = [
    "vacancy", "vacancies", "job", "hiring", "position", "deadline", "apply", "recruitment", "closing date",
    "we are looking", "is looking for", "job title", "opportunity", "career",
    "فرصه عمل", "فرص عمل", "شاغر", "شواغر", "مطلوب", "توظيف", "وظيفه", "وظائف", "للتقديم", "التقديم", "اعلان توظيف",
    "المسمى الوظيفي", "اخر موعد", "حاجتها", "السيره الذاتيه",
]
_NOT_JOB = ["تهنئه", "رحمه الله", "عزاء", "دوره تدريبيه مجانيه", "scholarship", "منحه دراسيه", "webinar", "ندوه"]


def is_job_post(text: str) -> bool:
    n = normalize(text)
    if len(n) < 25:
        return False
    hits = sum(1 for s in _JOB_SIGNALS if contains_term(n, normalize(s)))
    if any(contains_term(n, normalize(s)) for s in _NOT_JOB) and hits < 3:
        return False
    return hits >= 1


def _strip_line(s: str) -> str:
    s = re.sub(r"[*_`~]+", "", s or "")
    s = re.sub(r"^[\s#•\-–:：|]+|[\s•\-–:：|.,]+$", "", s)
    s = re.sub(r"\s+", " ", s)
    s = re.sub(r"^[^\w(\"“]+", "", s.strip())          # leading emoji / bullets
    s = re.sub(r"[^\w)\"”.+#]+$", "", s)
    return s.strip()


def _first_title_line(text: str):
    for ln in (text or "").split("\n"):
        s = _strip_line(re.sub(r"#\S+", "", ln))
        if not s or URL_RE.search(ln):
            continue
        n = normalize(s)
        if len(s) < 4 or len(s) > 110:
            continue
        if n in ("السلام عليكم", "السلام عليكم ورحمه الله وبركاته", "فرصه عمل", "فرص عمل", "اعلان", "اعلان توظيف", "job opportunity", "vacancy announcement", "we are hiring"):
            continue
        if re.match(r"^(السلام|مرحبا|hello|dear)", n):
            continue
        return s
    return None


_ROLE_WORDS = [
    "officer", "coordinator", "manager", "assistant", "specialist", "engineer", "director", "advisor", "adviser", "supervisor",
    "worker", "consultant", "analyst", "lead", "head of", "associate", "technician", "teacher", "trainer", "facilitator", "nurse",
    "doctor", "pharmacist", "accountant", "developer", "designer", "driver", "guard", "translator", "intern", "volunteer",
    "مسؤول", "منسق", "مدير", "مساعد", "موظف", "مهندس", "اخصائي", "اختصاصي", "مشرف", "مستشار", "استشاري", "محاسب", "مطور",
    "مبرمج", "مصمم", "مدرب", "ميسر", "معلم", "مدرس", "طبيب", "ممرض", "صيدلاني", "قابله", "سائق", "حارس", "مترجم", "مدخل",
    "عامل", "باحث", "فني", "رئيس", "قائد", "امين", "منشط", "مندوب", "مراقب", "خبير", "متطوع", "متدرب", "سكرتير",
]
_ROLE_NORM = [normalize(w) for w in _ROLE_WORDS]
_TITLE_PREFIX = re.compile(
    r"^(?:\(?\s*(?:اعاده نشر|إعادة نشر|re-?advertisement|readvertisement|readvertsiment|re-?posted|repost)\s*\)?\s*[-–:|]?\s*)"
    r"|^(?:اعلان توظيف|إعلان توظيف|اعلان شاغر وظيفي|إعلان شاغر وظيفي|اعلان عن شاغر وظيفي|إعلان عن شاغر وظيفي|اعلان وظيفي|إعلان وظيفي|"
    r"فرصه عمل|فرصة عمل|فرصه استشاريه|فرصة استشارية|شاغر وظيفي|job opportunity|vacancy announcement|vacancy|we are hiring|hiring)\s*[:：\-–|]*\s*", re.I)
_BIMUSAMMA = re.compile(r"(?:بمسمى|بمسمّى|بمسمي|بعنوان|لشغل وظيفه|لشغل وظيفة|لشغل منصب|لشغل شاغر|لشغل الشاغر|لشغل|لوظيفه|لوظيفة)\s*[:：]?\s*[\"“«']?([^\n\"”»']{3,90})")
_HAJA = re.compile(r"عن\s+(?:حاجتها|حاجته|رغبتها|رغبته)\s+(?:[إا]ل[ىي]\s+|في\s+|لـ?|ب)?\s*(?:تعيين|توظيف|استقطاب|التعاقد مع|لتعاقد مع|تعاقد مع|لتوظيف)?\s*([^\n]{3,90})")
_INVIS = re.compile(r"[\u200b-\u200f\u202a-\u202e\u2060\u2066-\u2069\ufeff]")
_HARAKAT = re.compile(r"[\u064B-\u0652\u0640]")


def clean_title(t: str):
    if not t:
        return None
    t = _INVIS.sub(" ", t)
    for _ in range(3):
        t2 = _TITLE_PREFIX.sub("", _strip_line(t))
        if t2 == t:
            break
        t = t2
    t = re.sub(r"^\s*(?:\d{1,2}\s*[-.)–]|\d\ufe0f?\u20e3|[•▪◾️🔹🔸⭕✅📌🔴🟢]+)\s*", "", t)
    t = _strip_line(t.strip("\"“”«»'"))
    t = re.sub(r"^(?:position|title|job)\s*[:：]\s*", "", t, flags=re.I)
    if t.startswith("(") and t.endswith(")") and t.count("(") == 1:
        t = t[1:-1].strip()
    for cut in ("، وذلك", ", وذلك", " وذلك ", " وفق ", "، وفق", " يتولى ", " وتتولى ", " حيث ", " بحيث "):
        i = t.find(cut)
        if i >= 6:
            t = t[:i].rstrip(" ،,.-–")
    if len(t) > 90:
        m = re.search(r"[،,.;:–-]", t[40:90])
        t = t[: 40 + m.start()] if m else t[:90].rsplit(" ", 1)[0]
    return t if len(t) >= 3 else None


def _has_role(line: str) -> bool:
    n = normalize(line)
    if any(contains_term(n, w) for w in _ROLE_NORM):
        return True
    return taxonomy.classify(line) != ["other"]


def _title_score(line: str, idx: int) -> int:
    n = normalize(line)
    sc = 0
    if _has_role(line):
        sc += 5
    if len(line) > 90:
        sc -= 3
    if re.match(r"^(منظمه|جمعيه|مؤسسه|الهيئه|هيئه|شركه|اسم الجهه|الجهه|organization|company)\b", n) and not any(contains_term(n, w) for w in _ROLE_NORM):
        sc -= 4
    if re.match(r"^(تعلن|يعلن|يسر|تسر|نعلن|اعلان|announcement)", n):
        sc -= 2
    gov, country, _ = taxonomy.locate(line)
    if (gov or country) and len(line) < 70 and not _has_role(line):
        sc -= 4
    if re.search(r"(deadline|اخر موعد|تاريخ|للتقديم|apply|http|واتس|whatsapp|\+?\d{7,})", n):
        sc -= 4
    if re.fullmatch(r"[\d\W_]+", line):
        sc -= 10
    if re.match(r"^(خبره|خبرة|ارفاق|وارفاق|مقابله|يجب|ان يكون|القدره|القدرة|اجاده|إجادة|معرفه|شهاده|حاصل|experience|ability|knowledge|must|minimum|degree|يفضل|المهام|المسؤوليات|الشروط|المؤهلات|المتطلبات|requirements|responsibilities)", n):
        sc -= 6
    if len(n.split()) == 1 and taxonomy.classify(line) != ["other"] and not any(contains_term(n, w) for w in _ROLE_NORM):
        sc -= 4
    return sc - idx // 3


def find_title(text: str):
    text = _HARAKAT.sub("", _INVIS.sub(" ", text or ""))
    m = _LABEL_TITLE.search(text)
    if m and clean_title(m.group(1)):
        return clean_title(m.group(1))
    m = re.search(r"(?im)\b(?:is|are)\s+(?:looking for|hiring|seeking|recruiting)\s*[:：]?\s*$\n+\s*(.{3,100})$", text)
    if m and clean_title(m.group(1)):
        return clean_title(m.group(1))
    m = _LOOKING_FOR.search(text)
    if m:
        t = clean_title(m.group(2))
        if t and not re.fullmatch(r"(?i)(for|a|an)?\s*:?", t):
            return t
    for rx in (_BIMUSAMMA, _HAJA):
        m = rx.search(text)
        if m:
            cand = clean_title(m.group(1))
            if cand and _has_role(cand):
                return cand
    m = _WANTED.search(text)
    if m:
        t = clean_title(m.group(1))
        if t and _has_role(t):
            return t
    best, best_sc = None, -99
    for i, ln in enumerate([l for l in text.split("\n") if l.strip()][:14]):
        if URL_RE.search(ln):
            continue
        c = clean_title(re.sub(r"#\S+", " ", ln))
        if not c or len(c) > 120:
            continue
        nc = normalize(c)
        if re.match(r"^(السلام|مرحبا|hello|dear|good morning|صباح)", nc):
            continue
        sc = _title_score(c, i)
        if sc > best_sc:
            best, best_sc = c, sc
    return best


def find_org(text: str):
    m = _LABEL_ORG.search(text or "")
    if m:
        return _strip_line(m.group(1))
    m = _LOOKING_FOR.search(text or "")
    if m and normalize(m.group(1)) not in ("we", "we are", "our team", "our company", "نحن", "i", "company"):
        return _strip_line(m.group(1))
    m = _AR_ANNOUNCE.search(text or "")
    if m:
        return _strip_line(m.group(1))
    m = _AR_ORG_HASHTAG.search(text or "")
    if m:
        return m.group(1).replace("_", " ").strip()
    m = _AR_ORG_INLINE.search(text or "")
    if m:
        return _strip_line(m.group(1))
    return None


def find_location_text(text: str):
    m = _LABEL_LOC.search(text or "")
    return _strip_line(m.group(1)) if m else None


_EMP = [
    ("internship", ["internship", "intern ", "trainee", "تدريب داخلي", "متدرب"]),
    ("consultancy", ["consultancy", "consultant", "استشاري", "استشاريه"]),
    ("volunteer", ["volunteer", "volunteering", "تطوع", "متطوع"]),
    ("part_time", ["part-time", "part time", "دوام جزئي"]),
    ("temporary", ["temporary", "short-term", "short term", "daily worker", "مؤقت", "مؤقته", "مياوم"]),
    ("contract", ["fixed-term", "fixed term", "contract", "عقد"]),
    ("full_time", ["full-time", "full time", "دوام كامل", "دوام كلي"]),
]


def find_emp_type(text: str, hint: str = None):
    if hint:
        h = hint.lower()
        for k, words in _EMP:
            if any(w.strip() in h for w in words):
                return k
        if "job" == h or "full" in h:
            return "full_time"
    n = normalize(text)
    for k, words in _EMP:
        if any(contains_term(n, normalize(w)) for w in words):
            return k
    return None


def find_work_mode(text: str):
    n = normalize(text)
    if any(contains_term(n, w) for w in ("hybrid", "هجين", "مختلط")):
        return "hybrid"
    if any(contains_term(n, w) for w in ("remote", "remotely", "work from home", "home based", "home-based", "عن بعد", "من المنزل", "اونلاين", "online job")):
        return "remote"
    if any(contains_term(n, w) for w in ("on-site", "onsite", "on site", "in office", "office based", "حضوري", "من المكتب")):
        return "onsite"
    return None


_YEARS_EN = re.compile(r"(?:minimum\s+(?:of\s+)?|at least\s+|min\.?\s*)?(\d{1,2})\s*(?:\+|or more|to\s*\d+|-\s*\d+)?\s*(?:years?|yrs?)\b[^.\n]{0,40}?(?:experience|exp)", re.I)
_YEARS_EN2 = re.compile(r"experience[^.\n]{0,25}?(\d{1,2})\s*\+?\s*(?:years?|yrs?)", re.I)
_YEARS_AR = re.compile(r"خبره[^.\n]{0,30}?(\d{1,2})\s*(?:سنوات|سنه|سنين|اعوام|عام)")
_YEARS_AR2 = re.compile(r"(\d{1,2})\s*(?:سنوات|سنه|سنين|اعوام|عام)\s*(?:من\s*)?(?:ال)?خبره")
_YEARS_AR_WORD = {"سنه": 1, "سنتين": 2, "سنتان": 2, "عامين": 2, "عام واحد": 1, "ثلاث سنوات": 3, "خمس سنوات": 5}


def find_experience(text: str, hint: str = None):
    """Return (level, years). level: none | fresh | 0-1 | 1-3 | 3-5 | 5-10 | 10+"""
    if hint:
        h = hint.lower()
        m = re.match(r"(\d+)\s*-\s*(\d+)", h)
        if m:
            y = int(m.group(1))
            return _level(y), y
        if h.startswith("0"):
            return "0-1", 0
        m = re.match(r"(\d+)\+", h)
        if m:
            y = int(m.group(1))
            return _level(y), y
    raw = fix_digits(text or "")
    n = normalize(raw)
    for w in ("no experience required", "no experience needed", "no prior experience", "لا يشترط خبره", "لا تشترط الخبره", "بدون خبره", "لا يشترط وجود خبره", "دون خبره"):
        if contains_term(n, w):
            return "none", 0
    for w in ("fresh graduate", "fresh graduates", "recent graduate", "حديث التخرج", "حديثي التخرج", "خريج حديث", "خريجين جدد"):
        if contains_term(n, w):
            return "fresh", 0
    for rx, src in ((_YEARS_EN, raw), (_YEARS_EN2, raw), (_YEARS_AR, n), (_YEARS_AR2, n)):
        m = rx.search(src)
        if m:
            y = int(m.group(1))
            if 0 <= y <= 40:
                return _level(y), y
    for w, y in _YEARS_AR_WORD.items():
        if contains_term(n, "خبره " + w) or contains_term(n, w + " خبره"):
            return _level(y), y
    return None, None


def _level(y: int) -> str:
    if y <= 0:
        return "0-1"
    if y < 1:
        return "0-1"
    if y < 3:
        return "1-3"
    if y < 5:
        return "3-5"
    if y < 10:
        return "5-10"
    return "10+"


_LANGS = {
    "ar": ["arabic", "العربيه", "اللغه العربيه"],
    "en": ["english", "الانجليزيه", "الانكليزيه", "اللغه الانكليزيه", "اللغه الانجليزيه", "انكليزي", "انجليزي"],
    "fr": ["french", "الفرنسيه", "فرنسي"],
    "tr": ["turkish", "التركيه", "تركي"],
    "ku": ["kurdish", "الكرديه", "كردي"],
}


def find_languages(text: str):
    n = normalize(text)
    out = []
    for code, words in _LANGS.items():
        if any(contains_term(n, w) for w in words):
            out.append(code)
    return out


_SALARY = re.compile(r"^[^\n]*(?:salary|remuneration|wage|pay|الراتب|راتب|الاجر|اجر|الأجر|اجر شهري)\b[^\n]*$", re.I | re.M)


def find_salary(text: str):
    for m in _SALARY.finditer(fix_digits(text or "")):
        line = _strip_line(m.group(0))
        if re.search(r"\d", line) and len(line) <= 140:
            return line
    return None


_SECTION_HEADS = {
    "responsibilities": [r"responsibilities", r"duties", r"key tasks", r"tasks and responsibilities", r"main tasks", r"job description",
                         r"key accountabilities", r"المهام", r"المسؤوليات", r"المهام والمسؤوليات", r"الوصف الوظيفي", r"مهام الوظيفه", r"مهام الوظيفة"],
    "qualifications": [r"qualifications", r"requirements", r"required qualifications", r"skills and experience", r"profile", r"competencies",
                       r"education", r"المؤهلات", r"المتطلبات", r"الشروط", r"الشروط المطلوبه", r"الشروط المطلوبة", r"المهارات", r"المؤهل العلمي"],
    "how_to_apply": [r"how to apply", r"to apply", r"application process", r"submission", r"طريقه التقديم", r"طريقة التقديم", r"للتقديم",
                     r"آلية التقديم", r"اليه التقديم", r"رابط التقديم"],
}
_HEAD_RE = {k: re.compile(r"^\s*[#*•\-]*\s*(?:" + "|".join(v) + r")\s*[:：]?\s*$|^\s*[#*•\-]*\s*(?:" + "|".join(v) + r")\s*[:：]\s*", re.I)
            for k, v in _SECTION_HEADS.items()}


def split_sections(text: str):
    """Split text under recognised headings. Returns dict section->text; the
    lead text before the first heading is the description."""
    out = {"description": [], "responsibilities": [], "qualifications": [], "how_to_apply": []}
    cur = "description"
    for ln in (text or "").split("\n"):
        matched = None
        for k, rx in _HEAD_RE.items():
            m = rx.match(ln)
            if m:
                matched = k
                rest = ln[m.end():].strip()
                break
        if matched:
            cur = matched
            if rest:
                out[cur].append(rest)
            continue
        out[cur].append(ln)
    return {k: clean_spaces("\n".join(v)) or None for k, v in out.items()}


_EDU = re.compile(r"^[^\n]*(?:bachelor|master'?s?|degree|diploma|phd|university|graduate of|بكالوريوس|اجازه جامعيه|إجازة جامعية|شهاده جامعيه|شهادة جامعية|ماجستير|دبلوم|دكتوراه|خريج|معهد)[^\n]*$", re.I | re.M)


def find_education(text: str):
    m = _EDU.search(text or "")
    if m:
        line = _strip_line(m.group(0))
        return line[:200] if line else None
    return None


def pick_apply_url(text: str, exclude_hosts=("t.me", "telegram.me")):
    urls = [u.rstrip(".,;") for u in URL_RE.findall(text or "")]
    for u in urls:
        if not any(h in u for h in exclude_hosts):
            return u
    return None


def snippet(text: str, n: int = 220) -> str:
    s = re.sub(r"\s+", " ", re.sub(r"https?://\S+|#\S+", " ", text or "")).strip()
    return (s[:n].rsplit(" ", 1)[0] + "…") if len(s) > n else s


def job_id(source_id: str, native_id: str) -> str:
    return hashlib.sha1(f"{source_id}|{native_id}".encode()).hexdigest()[:14]


# ---------------------------------------------------------------- main
def extract(raw: RawPost, src: dict, now: datetime = None):
    """RawPost -> (job, detail) or None when the post is not a job ad."""
    now = now or datetime.now(timezone.utc)
    text = clean_spaces(raw.text or "")
    if not raw.structured and not is_job_post(text):
        return None
    ref = now.date()
    if raw.published:
        try:
            ref = datetime.fromisoformat(raw.published.replace("Z", "+00:00")).date()
        except ValueError:
            pass

    title = clean_title(raw.title) if raw.title else find_title(text)
    if not title:
        return None
    org = _strip_line(raw.org) if raw.org else (find_org(text) or src.get("default_org"))

    loc_text = raw.location or find_location_text(text)
    gov, country, scope = taxonomy.locate(" ".join(filter(None, [loc_text, title])))
    if not country:
        gov, country, scope = taxonomy.locate(text[:1200])
    if not country and src.get("default_country"):
        country, scope = src["default_country"], ("syria" if src["default_country"] == "syria" else None)
    work_mode = find_work_mode(" ".join(filter(None, [title, loc_text, text[:1500]])))
    if work_mode == "remote" and scope is None:
        scope = "remote"

    deadline = raw.deadline or (find_deadline(text, ref) and find_deadline(text, ref).isoformat())
    emp = find_emp_type(text, raw.employment_type)
    exp_level, exp_years = find_experience(text, raw.experience_hint)
    langs = find_languages(text)
    cats = taxonomy.classify(title, text, raw.category_hints)
    if emp == "internship" and "internship" not in cats:
        cats.append("internship")
    if emp == "consultancy" and "consultancy" not in cats:
        cats.append("consultancy")
    if len(cats) > 1 and "other" in cats:
        cats.remove("other")

    sections = split_sections(text)
    full_ok = src.get("store_full_text", True)
    jid = job_id(raw.source_id, raw.native_id)
    city = None
    if loc_text:
        parts = [p.strip() for p in re.split(r"[,،\-–—/|()]", loc_text)]
        drop = {"syria", "سوريا", "سوريه", "sy", "syrian arab republic", "north west syria", "northwest syria",
                "north east syria", "northeast syria", "شمال غرب سوريا", "شمال شرق سوريا"}
        gov_names = set()
        if gov:
            g = next((x for x in taxonomy.load()["governorates"] if x["id"] == gov), None)
            if g:
                gov_names = {normalize(g["en"]), normalize(g["ar"])}
        for p_ in parts:
            np_ = normalize(p_)
            if not np_ or np_ in drop or np_ in gov_names or len(p_) > 40:
                continue
            if any(np_ in (normalize(n["en"]), normalize(n["ar"])) for n in taxonomy.load()["neighbors"]):
                continue
            city = _strip_line(p_)
            break

    job = {
        "id": jid,
        "title": title[:160],
        "org": org[:120] if org else None,
        "org_type": taxonomy.org_type(org or "", raw.org_type_hint or src.get("org_type_hint", "")),
        "cats": cats,
        "location": loc_text[:120] if loc_text else None,
        "gov": gov,
        "city": city,
        "country": country,
        "scope": scope,
        "work_mode": work_mode,
        "emp_type": emp,
        "exp_level": exp_level,
        "exp_years": exp_years,
        "langs": langs,
        "salary": find_salary(text),
        "published": raw.published,
        "first_seen": now.isoformat(timespec="seconds"),
        "deadline": deadline,
        "source": raw.source_id,
        "source_name": src.get("name", raw.source_id),
        "source_kind": src.get("type"),
        "reliability": src.get("reliability", "unverified"),
        "url": raw.url,
        "apply_url": raw.apply_url or pick_apply_url(text),
        "snippet": snippet(sections.get("description") or text) if full_ok else None,
        "links": [],
        "forwarded": raw.forwarded_from,
        "possible_dup": None,
    }
    detail = {
        "id": jid,
        "description": (sections["description"] if full_ok else None),
        "responsibilities": sections["responsibilities"] if full_ok else None,
        "qualifications": sections["qualifications"] if full_ok else None,
        "education": find_education(text),
        "experience": (f"{exp_years}+ years" if exp_years else None),
        "skills": [],
        "langs": langs,
        "salary": job["salary"],
        "how_to_apply": sections["how_to_apply"] if full_ok else None,
        "full_text_allowed": bool(full_ok),
    }
    return job, detail
