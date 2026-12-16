"""Authoritative strength metrics; clients only format these values.

- Volume counts working (non-warm-up) weighted sets only: reps x kg. Bodyweight sets add 0, so
  volume is a load proxy, not total work.
- Estimated 1RM uses the Epley formula w * (1 + reps / 30). It is only reported for 1-12 reps,
  where the formula stays within a few percent of tested maxima; higher-rep sets get no estimate.
"""

from dataclasses import dataclass
from decimal import ROUND_HALF_UP, Decimal

E1RM_MAX_REPS = 12
KG = Decimal("0.01")
E1RM_STEP = Decimal("0.1")


@dataclass(frozen=True)
class SetValues:
    reps: int | None
    weight_kg: Decimal | None
    duration_seconds: int | None
    is_warmup: bool


def set_volume(item: SetValues) -> Decimal:
    if item.is_warmup or not item.reps or not item.weight_kg:
        return Decimal(0)
    return (item.weight_kg * item.reps).quantize(KG, rounding=ROUND_HALF_UP)


def estimated_1rm(item: SetValues) -> Decimal | None:
    if item.is_warmup or not item.weight_kg or not item.reps or item.reps > E1RM_MAX_REPS:
        return None
    # Multiply before dividing by 30 so exact .x5 midpoints (e.g. 52.5 * 37 / 30 = 64.75)
    # do not lose precision to a repeating intermediate decimal before ROUND_HALF_UP.
    value = item.weight_kg if item.reps == 1 else (item.weight_kg * (30 + item.reps)) / 30
    return value.quantize(E1RM_STEP, rounding=ROUND_HALF_UP)


@dataclass(frozen=True)
class Bests:
    """Best values over working sets; None means no qualifying set."""

    max_weight_kg: Decimal | None = None
    best_e1rm_kg: Decimal | None = None
    best_set_volume_kg: Decimal | None = None
    max_reps: int | None = None
    max_duration_seconds: int | None = None


def _max(values):
    present = [v for v in values if v is not None]
    return max(present) if present else None


def bests(items: list[SetValues]) -> Bests:
    working = [item for item in items if not item.is_warmup]
    volumes = [set_volume(item) for item in working]
    return Bests(
        max_weight_kg=_max(
            item.weight_kg or None
            for item in working
            if (item.reps or 0) > 0 or (item.duration_seconds or 0) > 0
        ),
        best_e1rm_kg=_max(estimated_1rm(item) for item in working),
        best_set_volume_kg=_max(v for v in volumes if v > 0),
        max_reps=_max(item.reps or None for item in working),
        max_duration_seconds=_max(item.duration_seconds or None for item in working),
    )


RECORD_KINDS = (
    "max_weight_kg",
    "best_e1rm_kg",
    "best_set_volume_kg",
    "max_reps",
    "max_duration_seconds",
)
# Which records are meaningful for each measure; e.g. max reps of a weighted lift is not a PR.
RECORDS_BY_MEASURE = {
    "weight_reps": ("max_weight_kg", "best_e1rm_kg", "best_set_volume_kg"),
    "reps": ("max_reps",),
    "duration": ("max_duration_seconds",),
}


def new_records(measure: str, current: Bests, previous: Bests | None) -> list[str]:
    """Records this workout beat. A first-ever session sets no records: nothing to beat yet."""
    if previous is None:
        return []
    beaten = []
    for kind in RECORDS_BY_MEASURE[measure]:
        now, before = getattr(current, kind), getattr(previous, kind)
        if now is not None and before is not None and now > before:
            beaten.append(kind)
    return beaten
