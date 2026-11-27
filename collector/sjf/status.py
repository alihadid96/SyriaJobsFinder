"""Job status from the published deadline. A source being unreachable never
expires a job; it only adds the 'source_unavailable' flag."""
from datetime import date, datetime, timedelta

NEW_HOURS = 24
SOON_DAYS = 3


def compute(job: dict, today: date, now: datetime) -> str:
    dl = job.get("deadline")
    if dl:
        try:
            d = date.fromisoformat(dl[:10])
        except ValueError:
            d = None
        if d:
            if d < today:
                return "expired"
            if d == today:
                return "closing_today"
            if d - today <= timedelta(days=SOON_DAYS):
                return "closing_soon"
    if job.get("source_unavailable") and not dl:
        return "source_unavailable"
    fs = job.get("published") or job.get("first_seen")
    try:
        t = datetime.fromisoformat(fs.replace("Z", "+00:00"))
        if t.tzinfo is None:
            t = t.replace(tzinfo=now.tzinfo)
        if now - t <= timedelta(hours=NEW_HOURS):
            return "new"
    except (AttributeError, ValueError):
        pass
    return "active" if dl else "deadline_unknown"
