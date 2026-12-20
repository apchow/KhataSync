"""python -m khatacredit.train : retrain the models and print their test metrics."""

import json

from .models import _round, load

if __name__ == "__main__":
    print(json.dumps(_round(load(retrain=True).metrics), indent=2))
