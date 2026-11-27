"""Text normalization shared by extraction, classification, dedupe and search.

The Android app implements the same rules (TextNorm.kt) so that search terms
match the pre-computed search text in the feed.
"""
import re
import unicodedata

_TASHKEEL = re.compile(r"[ؐ-ًؚ-ٰٟۖ-ۭـ]")
_AR_DIGITS = str.maketrans("٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹", "01234567890123456789")
_AR_MAP = str.maketrans({
    "أ": "ا", "إ": "ا", "آ": "ا", "ٱ": "ا",
    "ة": "ه", "ى": "ي", "ؤ": "و", "ئ": "ي", "ڤ": "ف", "گ": "ك", "ک": "ك", "ی": "ي",
    "،": ",", "؛": ";", "؟": "?",
})
_NON_WORD = re.compile(r"[^\w&+#\-/ ]+", re.UNICODE)
_SPACES = re.compile(r"\s+")
_ARABIC_CHAR = re.compile(r"[؀-ۿ]")


def fix_digits(text: str) -> str:
    return (text or "").translate(_AR_DIGITS)


def normalize(text: str) -> str:
    """Lowercase, strip Arabic diacritics, unify letter variants and digits."""
    if not text:
        return ""
    t = unicodedata.normalize("NFKC", text)
    t = _TASHKEEL.sub("", t)
    t = t.translate(_AR_DIGITS).translate(_AR_MAP).lower()
    t = t.replace("_", " ")
    t = _NON_WORD.sub(" ", t)
    return _SPACES.sub(" ", t).strip()


def has_arabic(text: str) -> bool:
    return bool(_ARABIC_CHAR.search(text or ""))


_term_cache: dict = {}


def term_regex(term: str):
    """Latin terms match on word boundaries; Arabic terms match as substrings
    (so the article/prefix forms like "المحاسب" or "والمحاسبه" still match)."""
    r = _term_cache.get(term)
    if r is None:
        esc = re.escape(term)
        if has_arabic(term):
            r = re.compile(esc)
        else:
            r = re.compile(r"(?<![a-z0-9])" + esc + r"(?![a-z0-9])")
        _term_cache[term] = r
    return r


def contains_term(norm_text: str, norm_term: str) -> bool:
    if not norm_term:
        return False
    return term_regex(norm_term).search(norm_text) is not None


def clean_spaces(text: str) -> str:
    if not text:
        return ""
    lines = [_SPACES.sub(" ", ln).strip() for ln in text.replace("\r", "").split("\n")]
    out, blank = [], 0
    for ln in lines:
        if ln:
            out.append(ln)
            blank = 0
        else:
            blank += 1
            if blank == 1 and out:
                out.append("")
    return "\n".join(out).strip()
