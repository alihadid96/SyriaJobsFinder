from .reliefweb import ReliefWeb
from .telegram import Telegram
from .web import Rss, Html, Disabled
from .jobsy import JobSy

REGISTRY = {
    "reliefweb": ReliefWeb,
    "telegram": Telegram,
    "rss": Rss,
    "html": Html,
    "jobsy": JobSy,
    "facebook": Disabled,
    "linkedin": Disabled,
}
