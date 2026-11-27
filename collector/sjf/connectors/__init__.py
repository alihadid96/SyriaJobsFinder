from .reliefweb import ReliefWeb
from .telegram import Telegram
from .web import Rss, Html, Disabled

REGISTRY = {
    "reliefweb": ReliefWeb,
    "telegram": Telegram,
    "rss": Rss,
    "html": Html,
    "facebook": Disabled,
    "linkedin": Disabled,
}
