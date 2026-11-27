from dataclasses import dataclass, field
from typing import Optional


@dataclass
class RawPost:
    """One item as a connector found it, before extraction."""
    source_id: str
    native_id: str                 # stable id inside the source (post number, job id, URL)
    url: str                       # link to the original advertisement
    text: str = ""                 # full plain text of the post / page
    title: Optional[str] = None    # structured fields, when the source provides them
    org: Optional[str] = None
    org_type_hint: Optional[str] = None
    location: Optional[str] = None
    published: Optional[str] = None   # ISO 8601
    deadline: Optional[str] = None    # ISO date YYYY-MM-DD
    apply_url: Optional[str] = None
    employment_type: Optional[str] = None
    experience_hint: Optional[str] = None
    category_hints: list = field(default_factory=list)
    image_urls: list = field(default_factory=list)
    forwarded_from: Optional[str] = None
    structured: bool = False        # True when title/org came from an API, not free text


# Fields every published job carries. Missing values stay None and the app
# shows "Not specified"; nothing is ever guessed.
JOB_FIELDS = [
    "id", "title", "org", "org_type", "cats", "location", "gov", "city", "country", "scope",
    "work_mode", "emp_type", "exp_level", "exp_years", "langs", "salary", "published", "first_seen",
    "deadline", "source", "source_name", "source_kind", "reliability", "url", "apply_url", "snippet",
    "links", "forwarded", "possible_dup",
]

DETAIL_FIELDS = [
    "id", "description", "responsibilities", "qualifications", "education", "experience", "skills",
    "langs", "salary", "how_to_apply", "full_text_allowed",
]
