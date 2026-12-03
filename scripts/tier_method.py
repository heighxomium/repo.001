#!/usr/bin/env python3
"""The tier method, in one place.

Both the updater that writes heroes.json and the validator that checks it run
this code. If the two had their own copy of the rule they would drift, and a
file that the updater produced could fail the check that is supposed to prove
the update was correct.

The method, in the order it is applied (Revision 2.1 of
docs/temp/canvas-12022026.md):

  1. Shrink each win rate toward the roster mean, by how much it was measured.
  2. Gate the heroes whose sample is too thin to rank: they keep the tier they
     had, and they do not take a slot in the population bands.
  3. Band the remaining heroes by score: S+ is the top 10 %, S runs to 25 %,
     A to 55 %, B to 80 %, C takes the rest.
  4. Damp the boundary: a tier only changes when the score clears the band
     cut-off by the hysteresis margin.
  5. Apply the absolute floors as a downward veto, and only downward.

Step 5 is applied last on purpose. A floor is a statement about the score
("S+ needs 56 or more"), so it is absolute: no amount of hysteresis may keep a
hero in a tier its own numbers do not support.

Only the standard library is used, so this module runs anywhere Python does.
"""

TIERS = ("S+", "S", "A", "B", "C")
TIER_RANK = {name: index for index, name in enumerate(TIERS)}

# The parameters the refresh plan declares. They are repeated here only so the
# module can be used on its own; the updater and the validator both read the
# plan, and the plan is the authority.
DEFAULT_PARAMS = {
    "bands": {"S+": 0.10, "S": 0.25, "A": 0.55, "B": 0.80},
    "floors": {"S+": 56.0, "S": 53.0, "A": 50.5, "B": 48.0},
    "shrinkPriorAppearance": 0.002,
    "unstableAppearance": 0.005,
    "hysteresis": 0.4,
}

# The ban rate enters the score with this weight, as the published tier method
# does: the ban rate is the share of a hero's appearances that ended in a ban,
# and it is used exactly as the API reports it.
BAN_WEIGHT = 0.25


class TierError(ValueError):
    """The parameters or the records are not usable."""


def validate_params(params):
    """Raise if the parameters cannot describe a tier method."""
    for key in ("bands", "floors", "shrinkPriorAppearance",
                "unstableAppearance", "hysteresis"):
        if key not in params:
            raise TierError("the tier parameters are missing %r" % key)
    bands = params["bands"]
    floors = params["floors"]
    for key, value in (("shrinkPriorAppearance", params["shrinkPriorAppearance"]),
                        ("unstableAppearance", params["unstableAppearance"])):
        if not isinstance(value, (int, float)) or not 0 < value < 1:
            raise TierError("%s must be a rate between 0 and 1" % key)
    if params["shrinkPriorAppearance"] > params["unstableAppearance"]:
        raise TierError("shrinkPriorAppearance must not exceed unstableAppearance")
    if not isinstance(params["hysteresis"], (int, float)) or params["hysteresis"] < 0:
        raise TierError("hysteresis must be a non-negative number of points")
    shares = [bands.get(tier) for tier in TIERS[:-1]]
    if any(not isinstance(value, (int, float)) for value in shares):
        raise TierError("bands must give a number for every tier except %s" % TIERS[-1])
    if list(shares) != sorted(shares) or shares[0] <= 0 or shares[-1] >= 1:
        raise TierError("bands must increase and stay inside (0, 1)")
    values = [floors.get(tier) for tier in TIERS[:-1]]
    if any(not isinstance(value, (int, float)) for value in values):
        raise TierError("floors must give a number for every tier except %s" % TIERS[-1])
    if list(values) != sorted(values, reverse=True):
        raise TierError("floors must decrease from %s to %s"
                        % (TIERS[0], TIERS[-2]))
    return params


def roster_mean(records):
    """The roster's mean win rate, weighted by how often each hero was seen.

    Every game contributes one hero's win, so the mean over the roster is the
    appearance-weighted mean of the win rates.
    """
    total_weight = sum(record["pickRate"] for record in records)
    if total_weight <= 0:
        raise TierError("the roster has no appearances at all")
    weighted = sum(record["winRate"] * record["pickRate"] for record in records)
    return weighted / total_weight


def score_records(records, params):
    """Shrink the win rates, compute the scores, and flag the thin samples.

    The record dictionaries are updated in place and returned, with the added
    keys winRateAdj, score and unstable.
    """
    validate_params(params)
    mean = roster_mean(records)
    prior = float(params["shrinkPriorAppearance"])
    unstable_at = float(params["unstableAppearance"])
    for record in records:
        weight = record["pickRate"]
        denominator = weight + prior
        record["winRateAdj"] = ((weight * record["winRate"] + prior * mean)
                                / denominator) if denominator > 0 else mean
        record["score"] = (100.0 * record["winRateAdj"]
                            + BAN_WEIGHT * 100.0 * record["banRate"])
        record["unstable"] = weight < unstable_at
    return records, mean


def band_for(rank, size, bands):
    """The band a hero falls in by its position in the ordered roster."""
    share = (rank + 1) / size
    for tier in TIERS[:-1]:
        if share <= bands[tier]:
            return tier
    return TIERS[-1]


def floor_tier(score, floors):
    """The best tier a score supports on its own."""
    for tier in TIERS[:-1]:
        if score >= floors[tier]:
            return tier
    return TIERS[-1]


def band_boundaries(banded, records):
    """The cut-off score of each band: the lowest score still inside it."""
    boundaries = {}
    for tier in TIERS[:-1]:
        scores = [record["score"] for record in records
                  if banded.get(record["id"]) == tier]
        boundaries[tier] = min(scores) if scores else None
    return boundaries


def worse(first, second):
    """The lower of two tiers. S+ is the best, C the worst."""
    return first if TIER_RANK[first] >= TIER_RANK[second] else second


def prepare(records, params):
    """Score, gate, band, and apply the floors. No damping yet.

    This is everything the method does apart from holding a tier back, so it
    is also what the validator recomputes when it checks that the tiers in the
    file follow the method.
    """
    validate_params(params)
    records, mean = score_records(records, params)
    bands = params["bands"]
    floors = params["floors"]

    # Step 2: the gate. A hero below the appearance threshold has too few
    # games for its numbers to be stable, so it is ranked below the heroes
    # whose numbers are stable instead of competing for a band slot.
    gated = [record["id"] for record in records if record["unstable"]]
    gated_set = set(gated)
    stable = [record for record in records if record["id"] not in gated_set]
    stable.sort(key=lambda record: (-record["score"], record["id"]))

    # Step 3: the bands. The population is the heroes with stable samples.
    banded = {}
    for rank, record in enumerate(stable):
        banded[record["id"]] = band_for(rank, len(stable), bands)
    boundaries = band_boundaries(banded, stable)

    # Step 5: the floors, as a downward veto only. A floor is a statement
    # about the score ("S+ needs 56 or more"), so it is absolute.
    floored = {}
    for record in stable:
        allowed = floor_tier(record["score"], floors)
        floored[record["id"]] = worse(banded[record["id"]], allowed)

    return {
        "records": records,
        "mean": mean,
        "gated": gated,
        "stable": stable,
        "banded": banded,
        "floored": floored,
        "boundaries": boundaries,
    }


def compute(records, previous, params):
    """Compute the tier of every hero.

    `records` are dictionaries with id, winRate, pickRate and banRate.
    `previous` maps a hero id to the tier that hero had before this run; it is
    what the sample gate carries forward and what the damping holds.

    The returned dictionary has:
      tiers     {hero id: tier}
      held      [hero id] — the tier was kept because the score had not
                cleared the band cut-off by the hysteresis margin
      gated     [hero id] — the sample was too thin to rank, so the previous
                tier was carried forward
      banded    {hero id: band} — the band before the damping and the veto
      mean      the roster's appearance-weighted mean win rate
    """
    prepared = prepare(records, params)
    bands = params["bands"]
    floors = params["floors"]
    hysteresis = float(params["hysteresis"])

    records = prepared["records"]
    stable = prepared["stable"]
    banded = prepared["banded"]
    boundaries = prepared["boundaries"]

    tiers = {}
    held = []
    for record in stable:
        band = banded[record["id"]]
        tier = band
        old = previous.get(record["id"])
        if old in TIER_RANK and old != band:
            # Step 4: the damping. A change only sticks when the score has
            # cleared the cut-off it crossed by the margin. A promotion into a
            # band must clear that band's floor by the margin; a demotion out
            # of a band must fall below that band's floor by the margin.
            margin = hysteresis
            if TIER_RANK[band] < TIER_RANK[old]:
                # A promotion: the hero has climbed into a better band, and
                # it only sticks once the score clears that band's cut-off.
                boundary = boundaries.get(band)
                if boundary is not None and record["score"] < boundary + margin:
                    tier = old
                    held.append(record["id"])
            else:
                # A demotion: the hero has fallen out of its band, and it only
                # happens once the score falls below that band's cut-off.
                boundary = boundaries.get(old)
                if boundary is not None and record["score"] > boundary - margin:
                    tier = old
                    held.append(record["id"])
        tiers[record["id"]] = tier

    # Step 5 again, and last: the floors are absolute, so no amount of
    # hysteresis may keep a hero in a tier its own numbers do not support.
    for record in stable:
        tiers[record["id"]] = worse(tiers[record["id"]],
                                     floor_tier(record["score"], floors))

    # The gated heroes keep the tier they had. Their rates are still the ones
    # measured in this window; only the tier is carried forward.
    for record in records:
        if record["id"] in set(prepared["gated"]):
            old = previous.get(record["id"])
            if old in TIER_RANK:
                tiers[record["id"]] = old
            else:
                # Nothing to carry forward: rank it on the floors alone.
                tiers[record["id"]] = floor_tier(record["score"], floors)

    # The heroes whose tier is not the band they were put in: the damping
    # held them back, or the floors vetoed them down. The list is stable for
    # a given set of numbers — the tiers themselves converge after one run —
    # so a run that changes nothing else does not rewrite the file.
    adjusted = [record["id"] for record in stable
                if tiers[record["id"]] != banded[record["id"]]]

    return {
        "tiers": tiers,
        "held": held,
        "adjusted": adjusted,
        "gated": list(prepared["gated"]),
        "banded": banded,
        "floored": prepared["floored"],
        "mean": prepared["mean"],
        "records": records,
    }


def counts(tiers):
    """How many heroes sit in each tier."""
    result = {tier: 0 for tier in TIERS}
    for tier in tiers.values():
        if tier in result:
            result[tier] += 1
    return result
